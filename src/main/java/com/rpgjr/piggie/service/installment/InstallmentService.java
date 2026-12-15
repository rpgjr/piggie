package com.rpgjr.piggie.service.installment;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rpgjr.piggie.enums.InstallmentStatus;
import com.rpgjr.piggie.enums.PaymentStatus;
import com.rpgjr.piggie.enums.TrackerRole;
import com.rpgjr.piggie.enums.TrackerType;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.installment.PayRequest;
import com.rpgjr.piggie.model.dto.installment.PlanRequest;
import com.rpgjr.piggie.model.dto.installment.PlanResponse;
import com.rpgjr.piggie.model.dto.installment.PlanUpdateRequest;
import com.rpgjr.piggie.model.dto.tracker.MemberResponse;
import com.rpgjr.piggie.model.entity.installment.InstallmentPayment;
import com.rpgjr.piggie.model.entity.installment.InstallmentPaymentShare;
import com.rpgjr.piggie.model.entity.installment.InstallmentPlan;
import com.rpgjr.piggie.repository.installment.InstallmentPaymentRepository;
import com.rpgjr.piggie.repository.installment.InstallmentPaymentShareRepository;
import com.rpgjr.piggie.repository.installment.InstallmentPlanRepository;
import com.rpgjr.piggie.service.account.AccountService;
import com.rpgjr.piggie.service.tracker.TrackerMemberService;
import com.rpgjr.piggie.service.tracker.TrackerService;
import com.rpgjr.piggie.service.user.UserService;

import lombok.RequiredArgsConstructor;

/** Purchases paid in parts. Adding a plan writes the whole schedule; each month is then marked paid. */
@Service
@RequiredArgsConstructor
public class InstallmentService {

    private final InstallmentPlanRepository planRepository;
    private final InstallmentPaymentRepository paymentRepository;
    private final InstallmentPaymentShareRepository shareRepository;
    private final UserService userService;
    private final TrackerMemberService memberService;
    private final TrackerService trackerService;
    private final AccountService accountService;
    private final Clock clock;

    private static final int MAX_TERMS = 120;

    @Transactional(readOnly = true)
    public List<PlanResponse> list(Long trackerId, AuthUser caller) {
        memberService.requireMember(trackerId, caller);
        trackerService.requireType(trackerId, TrackerType.INSTALLMENT);
        return build(trackerId);
    }

    @Transactional
    public List<PlanResponse> add(Long trackerId, PlanRequest request, AuthUser caller) {
        requireWritable(trackerId, caller);
        BigDecimal down = request.downPayment() == null ? BigDecimal.ZERO : request.downPayment();
        if (down.compareTo(request.totalAmount()) >= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DOWN_PAYMENT", "The down payment must be less than the total.");
        }
        int dueDay = request.dueDay() != null ? request.dueDay() : request.startDate().getDayOfMonth();
        BigDecimal financed = request.totalAmount().subtract(down);
        BigDecimal fixedMonthly = request.monthlyAmount();
        if (fixedMonthly == null && request.termMonths() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TERM_REQUIRED", "Enter the months to pay or the monthly payment.");
        }
        int terms = fixedMonthly != null ? financed.divide(fixedMonthly, 0, RoundingMode.CEILING).intValueExact() : request.termMonths();
        if (terms > MAX_TERMS) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TERM_TOO_LONG", "That is more than " + MAX_TERMS + " months. Raise the monthly payment.");
        }
        List<MemberResponse> payers = List.of();
        boolean split = request.splitWith() != null && !request.splitWith().isEmpty();
        if (split) {
            List<MemberResponse> eligible = memberService.list(trackerId, caller).stream().filter(m -> m.role() != TrackerRole.VIEWER).toList();
            payers = eligible.stream().filter(m -> request.splitWith().contains(m.userId())).toList();
            if (payers.size() < 2 || payers.size() != request.splitWith().stream().distinct().count()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "SPLIT_NEEDS_MEMBERS", "Choose two or more members of this tracker to split with.");
            }
        }
        if (request.paidMonths() != null && request.paidMonths() > terms) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TOO_MANY_PAID", "More months are paid than the plan has.");
        }

        InstallmentPlan plan = new InstallmentPlan();
        plan.setTrackerId(trackerId);
        plan.setAccountId(accountService.defaultAccountId(trackerId));
        plan.setName(request.name().trim());
        plan.setMerchant(request.merchant() == null || request.merchant().isBlank() ? null : request.merchant().trim());
        plan.setScope(trackerService.byId(trackerId).scope());
        plan.setTotalAmount(request.totalAmount());
        plan.setDownPayment(down);
        plan.setTermMonths(terms);
        plan.setMonthlyAmount(fixedMonthly != null ? fixedMonthly : financed.divide(BigDecimal.valueOf(terms), 2, RoundingMode.HALF_UP));
        plan.setSplit(split);
        plan.setPurchasedOn(request.purchasedOn());
        plan.setStartDate(request.startDate());
        plan.setDueDay(dueDay);
        plan.setCreatedBy(caller.id());
        plan.setCreatedAt(LocalDateTime.now(clock));
        planRepository.save(plan);
        List<InstallmentPayment> rows = fixedMonthly != null ? scheduleFixed(plan.getId(), financed, fixedMonthly, terms, request.startDate(), dueDay)
                : schedule(plan.getId(), financed, terms, request.startDate(), dueDay);
        paymentRepository.saveAll(rows);
        List<InstallmentPaymentShare> shares = split ? shareRepository.saveAll(sharesOf(rows, payers)) : List.of();
        markEarlierMonthsPaid(rows, shares, request.paidMonths() == null ? 0 : request.paidMonths(), caller.id());
        refreshStatus(plan);
        return build(trackerId);
    }

    /** Only the name and store change. The amounts and months stay, because the schedule was made from them. */
    @Transactional
    public List<PlanResponse> update(Long trackerId, Long planId, PlanUpdateRequest request, AuthUser caller) {
        requireWritable(trackerId, caller);
        InstallmentPlan plan = load(trackerId, planId);
        plan.setName(request.name().trim());
        plan.setMerchant(request.merchant() == null || request.merchant().isBlank() ? null : request.merchant().trim());
        planRepository.save(plan);
        return build(trackerId);
    }

    @Transactional
    public List<PlanResponse> remove(Long trackerId, Long planId, AuthUser caller) {
        requireWritable(trackerId, caller);
        InstallmentPlan plan = load(trackerId, planId);
        plan.setStatus(InstallmentStatus.CANCELLED);
        planRepository.save(plan);
        return build(trackerId);
    }

    @Transactional
    public List<PlanResponse> pay(Long trackerId, Long planId, Long paymentId, PayRequest request, AuthUser caller) {
        requireWritable(trackerId, caller);
        InstallmentPlan plan = load(trackerId, planId);
        InstallmentPayment p = loadPayment(planId, paymentId);
        LocalDate paidOn = request != null && request.paidOn() != null ? request.paidOn() : LocalDate.now(clock);
        p.setStatus(PaymentStatus.PAID);
        p.setAmountPaid(p.getAmountDue());
        p.setPaidOn(paidOn);
        p.setPaidBy(caller.id());
        paymentRepository.save(p);
        // Marking the whole month paid settles everyone's part of it.
        for (InstallmentPaymentShare share : shareRepository.findAllByPaymentIdOrderByIdAsc(p.getId())) {
            if (share.getPaidOn() == null) {
                share.setPaidOn(paidOn);
                shareRepository.save(share);
            }
        }
        refreshStatus(plan);
        return build(trackerId);
    }

    /** Takes a payment back, for one that was marked by mistake. */
    @Transactional
    public List<PlanResponse> unpay(Long trackerId, Long planId, Long paymentId, AuthUser caller) {
        requireWritable(trackerId, caller);
        InstallmentPlan plan = load(trackerId, planId);
        InstallmentPayment p = loadPayment(planId, paymentId);
        p.setStatus(PaymentStatus.PENDING);
        p.setAmountPaid(BigDecimal.ZERO);
        p.setPaidOn(null);
        p.setPaidBy(null);
        paymentRepository.save(p);
        for (InstallmentPaymentShare share : shareRepository.findAllByPaymentIdOrderByIdAsc(p.getId())) {
            share.setPaidOn(null);
            shareRepository.save(share);
        }
        refreshStatus(plan);
        return build(trackerId);
    }

    /** One member marks their own part of a month paid or unpaid. The owner can do it for anyone. The month is paid once every part is. */
    @Transactional
    public List<PlanResponse> setSharePaid(Long trackerId, Long planId, Long paymentId, Long userId, boolean paid, AuthUser caller) {
        requireWritable(trackerId, caller);
        if (!caller.id().equals(userId)) {
            memberService.requireOwner(trackerId, caller);
        }
        InstallmentPlan plan = load(trackerId, planId);
        InstallmentPayment p = loadPayment(planId, paymentId);
        InstallmentPaymentShare share = shareRepository.findByPaymentIdAndUserId(paymentId, userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "That part does not exist."));
        share.setPaidOn(paid ? LocalDate.now(clock) : null);
        shareRepository.save(share);
        List<InstallmentPaymentShare> all = shareRepository.findAllByPaymentIdOrderByIdAsc(paymentId);
        boolean everyonePaid = all.stream().allMatch(x -> x.getPaidOn() != null);
        p.setAmountPaid(all.stream().filter(x -> x.getPaidOn() != null).map(InstallmentPaymentShare::getAmountDue).reduce(BigDecimal.ZERO, BigDecimal::add));
        p.setStatus(everyonePaid ? PaymentStatus.PAID : PaymentStatus.PENDING);
        p.setPaidOn(everyonePaid ? all.stream().map(InstallmentPaymentShare::getPaidOn).max(LocalDate::compareTo).orElse(null) : null);
        p.setPaidBy(everyonePaid ? caller.id() : null);
        paymentRepository.save(p);
        refreshStatus(plan);
        return build(trackerId);
    }

    // ---- helpers ----

    /** One row per month. The last row absorbs the rounding, so the rows add up to exactly the financed amount. */
    static List<InstallmentPayment> schedule(Long planId, BigDecimal financed, int terms, LocalDate start, int dueDay) {
        BigDecimal monthly = financed.divide(BigDecimal.valueOf(terms), 2, RoundingMode.HALF_UP);
        List<InstallmentPayment> rows = new ArrayList<>();
        BigDecimal allocated = BigDecimal.ZERO;
        for (int i = 1; i <= terms; i++) {
            YearMonth month = YearMonth.from(start).plusMonths(i - 1L);
            InstallmentPayment p = new InstallmentPayment();
            p.setPlanId(planId);
            p.setSeqNo(i);
            p.setDueDate(month.atDay(Math.min(dueDay, month.lengthOfMonth())));
            BigDecimal due = i == terms ? financed.subtract(allocated) : monthly;
            p.setAmountDue(due);
            allocated = allocated.add(due);
            rows.add(p);
        }
        return rows;
    }

    /** An older plan: its first months were paid before it was added. Each counts as paid on its due date, or today when that is still ahead. */
    private void markEarlierMonthsPaid(List<InstallmentPayment> rows, List<InstallmentPaymentShare> shares, int count, Long by) {
        LocalDate today = LocalDate.now(clock);
        for (InstallmentPayment p : rows.subList(0, count)) {
            LocalDate on = p.getDueDate().isAfter(today) ? today : p.getDueDate();
            p.setStatus(PaymentStatus.PAID);
            p.setAmountPaid(p.getAmountDue());
            p.setPaidOn(on);
            p.setPaidBy(by);
            for (InstallmentPaymentShare share : shares) {
                if (share.getPaymentId().equals(p.getId())) {
                    share.setPaidOn(on);
                }
            }
        }
        paymentRepository.saveAll(rows.subList(0, count));
        shareRepository.saveAll(shares);
    }

    /** Months of a fixed monthly payment: every month is the same and the last one takes what is left. */
    static List<InstallmentPayment> scheduleFixed(Long planId, BigDecimal financed, BigDecimal monthly, int terms, LocalDate start, int dueDay) {
        List<InstallmentPayment> rows = new ArrayList<>();
        BigDecimal allocated = BigDecimal.ZERO;
        for (int i = 1; i <= terms; i++) {
            YearMonth month = YearMonth.from(start).plusMonths(i - 1L);
            InstallmentPayment p = new InstallmentPayment();
            p.setPlanId(planId);
            p.setSeqNo(i);
            p.setDueDate(month.atDay(Math.min(dueDay, month.lengthOfMonth())));
            BigDecimal due = i == terms ? financed.subtract(allocated) : monthly;
            p.setAmountDue(due);
            allocated = allocated.add(due);
            rows.add(p);
        }
        return rows;
    }

    /** Each month divided equally between the people. The last person takes the cent that does not divide. */
    static List<InstallmentPaymentShare> sharesOf(List<InstallmentPayment> months, List<MemberResponse> people) {
        List<InstallmentPaymentShare> out = new ArrayList<>();
        BigDecimal count = BigDecimal.valueOf(people.size());
        for (InstallmentPayment month : months) {
            BigDecimal each = month.getAmountDue().divide(count, 2, RoundingMode.DOWN);
            BigDecimal given = BigDecimal.ZERO;
            for (int i = 0; i < people.size(); i++) {
                InstallmentPaymentShare s = new InstallmentPaymentShare();
                s.setPaymentId(month.getId());
                s.setUserId(people.get(i).userId());
                BigDecimal due = i == people.size() - 1 ? month.getAmountDue().subtract(given) : each;
                s.setAmountDue(due);
                given = given.add(due);
                out.add(s);
            }
        }
        return out;
    }

    private void refreshStatus(InstallmentPlan plan) {
        boolean done = paymentRepository.findAllByPlanIdOrderBySeqNoAsc(plan.getId()).stream()
                .allMatch(x -> x.getStatus() == PaymentStatus.PAID || x.getStatus() == PaymentStatus.SKIPPED);
        plan.setStatus(done ? InstallmentStatus.COMPLETED : InstallmentStatus.ACTIVE);
        planRepository.save(plan);
    }

    private List<PlanResponse> build(Long trackerId) {
        List<InstallmentPlan> plans = planRepository.findAllByTrackerIdAndStatusNotOrderByIdDesc(trackerId, InstallmentStatus.CANCELLED);
        if (plans.isEmpty()) {
            return List.of();
        }
        Map<Long, List<InstallmentPayment>> byPlan = paymentRepository
                .findAllByPlanIdInOrderByPlanIdAscSeqNoAsc(plans.stream().map(InstallmentPlan::getId).toList()).stream()
                .collect(Collectors.groupingBy(InstallmentPayment::getPlanId));
        LocalDate today = LocalDate.now(clock);
        Map<Long, List<PlanResponse.Share>> sharesByPayment = shareRepository
                .findAllByPaymentIdInOrderByIdAsc(byPlan.values().stream().flatMap(List::stream).map(InstallmentPayment::getId).toList()).stream()
                .collect(Collectors.groupingBy(InstallmentPaymentShare::getPaymentId, Collectors.mapping(
                        x -> new PlanResponse.Share(x.getUserId(), userService.findActiveById(x.getUserId()).map(u -> u.getDisplayName()).orElse("Removed user"),
                                x.getAmountDue(), x.getPaidOn()), Collectors.toList())));
        return plans.stream().map(plan -> toResponse(plan, byPlan.getOrDefault(plan.getId(), List.of()), today, sharesByPayment))
                .sorted(java.util.Comparator.comparing((PlanResponse r) -> r.status() == InstallmentStatus.COMPLETED)
                        .thenComparing(PlanResponse::nextDueDate, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())))
                .toList();
    }

    static PlanResponse toResponse(InstallmentPlan plan, List<InstallmentPayment> payments, LocalDate today) {
        return toResponse(plan, payments, today, new java.util.HashMap<>());
    }

    static PlanResponse toResponse(InstallmentPlan plan, List<InstallmentPayment> payments, LocalDate today, Map<Long, List<PlanResponse.Share>> shares) {
        List<PlanResponse.Payment> rows = payments.stream().map(p -> new PlanResponse.Payment(p.getId(), p.getSeqNo(),
                p.getDueDate(), p.getAmountDue(), p.getAmountPaid(), p.getPaidOn(),
                p.getStatus() == PaymentStatus.PENDING && p.getDueDate().isBefore(today) ? PaymentStatus.OVERDUE : p.getStatus(),
                shares.getOrDefault(p.getId(), List.of()))).toList();
        int paidCount = (int) rows.stream().filter(r -> r.status() == PaymentStatus.PAID).count();
        BigDecimal paid = rows.stream().map(PlanResponse.Payment::amountPaid).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal remaining = rows.stream().filter(r -> r.status() != PaymentStatus.SKIPPED)
                .map(r -> r.amountDue().subtract(r.amountPaid())).reduce(BigDecimal.ZERO, BigDecimal::add);
        PlanResponse.Payment next = rows.stream().filter(r -> r.status() == PaymentStatus.PENDING || r.status() == PaymentStatus.OVERDUE)
                .findFirst().orElse(null);
        int overdue = (int) rows.stream().filter(r -> r.status() == PaymentStatus.OVERDUE).count();
        return new PlanResponse(plan.getId(), plan.getName(), plan.getMerchant(), plan.getTotalAmount(), plan.getDownPayment(),
                plan.getTermMonths(), plan.getMonthlyAmount(), plan.getStartDate(), plan.getDueDay(), plan.getStatus(),
                paidCount, paid, remaining, next == null ? null : next.dueDate(), next == null ? null : next.amountDue(), overdue, rows, plan.isSplit(), plan.getPurchasedOn());
    }

    private InstallmentPlan load(Long trackerId, Long planId) {
        return planRepository.findByIdAndTrackerId(planId, trackerId)
                .filter(p -> p.getStatus() != InstallmentStatus.CANCELLED)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Plan not found."));
    }

    private InstallmentPayment loadPayment(Long planId, Long paymentId) {
        return paymentRepository.findByIdAndPlanId(paymentId, planId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Payment not found."));
    }

    private void requireWritable(Long trackerId, AuthUser caller) {
        memberService.requireWrite(trackerId, caller);
        trackerService.requireType(trackerId, TrackerType.INSTALLMENT);
    }
}

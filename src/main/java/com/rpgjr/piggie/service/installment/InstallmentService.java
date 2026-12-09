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
import com.rpgjr.piggie.enums.TrackerType;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.installment.PayRequest;
import com.rpgjr.piggie.model.dto.installment.PlanRequest;
import com.rpgjr.piggie.model.dto.installment.PlanResponse;
import com.rpgjr.piggie.model.entity.installment.InstallmentPayment;
import com.rpgjr.piggie.model.entity.installment.InstallmentPlan;
import com.rpgjr.piggie.repository.installment.InstallmentPaymentRepository;
import com.rpgjr.piggie.repository.installment.InstallmentPlanRepository;
import com.rpgjr.piggie.service.account.AccountService;
import com.rpgjr.piggie.service.tracker.TrackerMemberService;
import com.rpgjr.piggie.service.tracker.TrackerService;

import lombok.RequiredArgsConstructor;

/** Purchases paid in parts. Adding a plan writes the whole schedule; each month is then marked paid. */
@Service
@RequiredArgsConstructor
public class InstallmentService {

    private final InstallmentPlanRepository planRepository;
    private final InstallmentPaymentRepository paymentRepository;
    private final TrackerMemberService memberService;
    private final TrackerService trackerService;
    private final AccountService accountService;
    private final Clock clock;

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

        InstallmentPlan plan = new InstallmentPlan();
        plan.setTrackerId(trackerId);
        plan.setAccountId(accountService.defaultAccountId(trackerId));
        plan.setName(request.name().trim());
        plan.setMerchant(request.merchant() == null || request.merchant().isBlank() ? null : request.merchant().trim());
        plan.setScope(trackerService.byId(trackerId).scope());
        plan.setTotalAmount(request.totalAmount());
        plan.setDownPayment(down);
        plan.setTermMonths(request.termMonths());
        plan.setMonthlyAmount(financed.divide(BigDecimal.valueOf(request.termMonths()), 2, RoundingMode.HALF_UP));
        plan.setStartDate(request.startDate());
        plan.setDueDay(dueDay);
        plan.setCreatedBy(caller.id());
        plan.setCreatedAt(LocalDateTime.now(clock));
        planRepository.save(plan);
        paymentRepository.saveAll(schedule(plan.getId(), financed, request.termMonths(), request.startDate(), dueDay));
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
        p.setStatus(PaymentStatus.PAID);
        p.setAmountPaid(p.getAmountDue());
        p.setPaidOn(request != null && request.paidOn() != null ? request.paidOn() : LocalDate.now(clock));
        p.setPaidBy(caller.id());
        paymentRepository.save(p);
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
        return plans.stream().map(plan -> toResponse(plan, byPlan.getOrDefault(plan.getId(), List.of()), today))
                .sorted(java.util.Comparator.comparing((PlanResponse r) -> r.status() == InstallmentStatus.COMPLETED)
                        .thenComparing(PlanResponse::nextDueDate, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())))
                .toList();
    }

    static PlanResponse toResponse(InstallmentPlan plan, List<InstallmentPayment> payments, LocalDate today) {
        List<PlanResponse.Payment> rows = payments.stream().map(p -> new PlanResponse.Payment(p.getId(), p.getSeqNo(),
                p.getDueDate(), p.getAmountDue(), p.getAmountPaid(), p.getPaidOn(),
                p.getStatus() == PaymentStatus.PENDING && p.getDueDate().isBefore(today) ? PaymentStatus.OVERDUE : p.getStatus())).toList();
        int paidCount = (int) rows.stream().filter(r -> r.status() == PaymentStatus.PAID).count();
        BigDecimal paid = rows.stream().map(PlanResponse.Payment::amountPaid).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal remaining = rows.stream().filter(r -> r.status() != PaymentStatus.SKIPPED)
                .map(r -> r.amountDue().subtract(r.amountPaid())).reduce(BigDecimal.ZERO, BigDecimal::add);
        PlanResponse.Payment next = rows.stream().filter(r -> r.status() == PaymentStatus.PENDING || r.status() == PaymentStatus.OVERDUE)
                .findFirst().orElse(null);
        int overdue = (int) rows.stream().filter(r -> r.status() == PaymentStatus.OVERDUE).count();
        return new PlanResponse(plan.getId(), plan.getName(), plan.getMerchant(), plan.getTotalAmount(), plan.getDownPayment(),
                plan.getTermMonths(), plan.getMonthlyAmount(), plan.getStartDate(), plan.getDueDay(), plan.getStatus(),
                paidCount, paid, remaining, next == null ? null : next.dueDate(), next == null ? null : next.amountDue(), overdue, rows);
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

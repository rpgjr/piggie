package com.rpgjr.piggie.service.debt;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rpgjr.piggie.enums.DebtStatus;
import com.rpgjr.piggie.enums.TrackerType;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.debt.DebtEntryRequest;
import com.rpgjr.piggie.model.dto.debt.DebtPaymentRequest;
import com.rpgjr.piggie.model.dto.debt.DebtResponse;
import com.rpgjr.piggie.model.dto.debt.DebtSettleRequest;
import com.rpgjr.piggie.model.dto.debt.DebtResponse.Entry;
import com.rpgjr.piggie.model.dto.debt.DebtResponse.Payment;
import com.rpgjr.piggie.model.dto.debt.DebtResponse.Summary;
import com.rpgjr.piggie.model.entity.debt.DebtEntry;
import com.rpgjr.piggie.model.entity.debt.DebtPayment;
import com.rpgjr.piggie.repository.debt.DebtEntryRepository;
import com.rpgjr.piggie.repository.debt.DebtPaymentRepository;
import com.rpgjr.piggie.service.tracker.TrackerMemberService;
import com.rpgjr.piggie.service.tracker.TrackerService;

import lombok.RequiredArgsConstructor;

/** IOUs between you and one person: add what was borrowed or lent, record payments, see what is left. */
@Service
@RequiredArgsConstructor
public class DebtService {

    private final DebtEntryRepository entryRepository;
    private final DebtPaymentRepository paymentRepository;
    private final TrackerMemberService memberService;
    private final TrackerService trackerService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public DebtResponse list(Long trackerId, AuthUser caller) {
        memberService.requireMember(trackerId, caller);
        trackerService.requireType(trackerId, TrackerType.DEBT);
        return build(trackerId, caller);
    }

    @Transactional
    public DebtResponse addEntry(Long trackerId, DebtEntryRequest request, AuthUser caller) {
        requireWritableDebt(trackerId, caller);
        if (request.dueDate() != null && request.dueDate().isBefore(request.entryDate())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DUE_DATE", "The due date cannot come before the date of the debt.");
        }
        if (request.totalAmount() != null && request.totalAmount().compareTo(request.amount()) < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TOTAL_BELOW_SHARE", "The total cannot be less than the share that is owed.");
        }
        requireParties(trackerId, request.lenderId(), request.borrowerId());
        DebtEntry e = new DebtEntry();
        e.setLenderId(request.lenderId());
        e.setBorrowerId(request.borrowerId());
        e.setTrackerId(trackerId);
        e.setTitle(request.title().trim());
        e.setAmount(request.amount());
        e.setTotalAmount(request.totalAmount());
        e.setEntryDate(request.entryDate());
        e.setDueDate(request.dueDate());
        e.setNote(blankToNull(request.note()));
        e.setCreatedBy(caller.id());
        LocalDateTime now = LocalDateTime.now(clock);
        e.setCreatedAt(now);
        e.setUpdatedAt(now);
        entryRepository.save(e);
        return build(trackerId, caller);
    }

    /** Changes a debt. The amount cannot drop below what was already paid, and the status follows the new amount. */
    @Transactional
    public DebtResponse updateEntry(Long trackerId, Long entryId, DebtEntryRequest request, AuthUser caller) {
        requireWritableDebt(trackerId, caller);
        DebtEntry e = load(trackerId, entryId);
        if (request.dueDate() != null && request.dueDate().isBefore(request.entryDate())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DUE_DATE", "The due date cannot come before the date of the debt.");
        }
        if (request.amount().compareTo(e.getAmountPaid()) < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "BELOW_PAID", "The amount cannot be less than what is already paid.");
        }
        if (request.totalAmount() != null && request.totalAmount().compareTo(request.amount()) < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TOTAL_BELOW_SHARE", "The total cannot be less than the share that is owed.");
        }
        requireParties(trackerId, request.lenderId(), request.borrowerId());
        e.setTitle(request.title().trim());
        e.setAmount(request.amount());
        e.setTotalAmount(request.totalAmount());
        e.setEntryDate(request.entryDate());
        e.setDueDate(request.dueDate());
        e.setNote(blankToNull(request.note()));
        e.setLenderId(request.lenderId());
        e.setBorrowerId(request.borrowerId());
        recompute(e, caller.id());
        return build(trackerId, caller);
    }

    @Transactional
    public DebtResponse deleteEntry(Long trackerId, Long entryId, AuthUser caller) {
        requireWritableDebt(trackerId, caller);
        DebtEntry e = load(trackerId, entryId);
        e.setDeletedAt(LocalDateTime.now(clock));
        e.setUpdatedBy(caller.id());
        entryRepository.save(e);
        return build(trackerId, caller);
    }

    @Transactional
    public DebtResponse addPayment(Long trackerId, Long entryId, DebtPaymentRequest request, AuthUser caller) {
        requireWritableDebt(trackerId, caller);
        DebtEntry e = load(trackerId, entryId);
        BigDecimal remaining = e.getAmount().subtract(e.getAmountPaid());
        if (request.amount().compareTo(remaining) > 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "OVER_PAYMENT", "That is more than what is left to pay.");
        }
        savePayment(e, request.amount(), request.paidOn(), request.note(), caller);
        return build(trackerId, caller);
    }

    /**
     * Settles several debts with one payment. The amount is spread over them oldest first, each taking at most what it still
     * owes, so paying less than the total leaves the rest open. The debts must all go the same way (same lender and borrower).
     */
    @Transactional
    public DebtResponse settle(Long trackerId, DebtSettleRequest request, AuthUser caller) {
        requireWritableDebt(trackerId, caller);
        List<DebtEntry> chosen = request.entryIds().stream().distinct().map(id -> load(trackerId, id))
                .sorted(Comparator.comparing(DebtEntry::getEntryDate).thenComparing(DebtEntry::getId)).toList();
        DebtEntry first = chosen.get(0);
        boolean sameWay = chosen.stream().allMatch(e -> Objects.equals(e.getLenderId(), first.getLenderId())
                && Objects.equals(e.getBorrowerId(), first.getBorrowerId()));
        if (!sameWay) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MIXED_DIRECTIONS", "Pick debts that go the same way.");
        }
        BigDecimal open = chosen.stream().map(e -> e.getAmount().subtract(e.getAmountPaid())).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (open.signum() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ALREADY_PAID", "These debts are already paid.");
        }
        if (request.amount().compareTo(open) > 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "OVER_PAYMENT", "That is more than what is left to pay.");
        }
        spread(chosen, request.amount(), request.paidOn(), request.note(), caller);
        return build(trackerId, caller);
    }

    /**
     * Cancels debts against each other. Two people owe each other: the chosen debts one way and the other way each get the
     * same amount as a payment, so what is owed shrinks on both sides. The amount cannot be more than either side owes.
     */
    @Transactional
    public DebtResponse offset(Long trackerId, DebtSettleRequest request, AuthUser caller) {
        requireWritableDebt(trackerId, caller);
        List<DebtEntry> chosen = request.entryIds().stream().distinct().map(id -> load(trackerId, id))
                .sorted(Comparator.comparing(DebtEntry::getEntryDate).thenComparing(DebtEntry::getId)).toList();
        DebtEntry first = chosen.get(0);
        if (first.getLenderId() == null || first.getBorrowerId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PARTIES_REQUIRED", "Offsetting needs debts between two people.");
        }
        List<DebtEntry> forward = chosen.stream().filter(e -> Objects.equals(e.getLenderId(), first.getLenderId())
                && Objects.equals(e.getBorrowerId(), first.getBorrowerId())).toList();
        List<DebtEntry> back = chosen.stream().filter(e -> Objects.equals(e.getLenderId(), first.getBorrowerId())
                && Objects.equals(e.getBorrowerId(), first.getLenderId())).toList();
        if (forward.isEmpty() || back.isEmpty() || forward.size() + back.size() != chosen.size()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_OPPOSITE", "Pick debts that go both ways between the same two people.");
        }
        BigDecimal canCancel = owedOn(forward).min(owedOn(back));
        if (canCancel.signum() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ALREADY_PAID", "These debts are already paid.");
        }
        if (request.amount().compareTo(canCancel) > 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "OVER_PAYMENT", "The most that can be cancelled is what the smaller side owes.");
        }
        String note = blankToNull(request.note()) == null ? "Offset against debts the other way" : request.note().trim();
        spread(forward, request.amount(), request.paidOn(), note, caller);
        spread(back, request.amount(), request.paidOn(), note, caller);
        return build(trackerId, caller);
    }

    private static BigDecimal owedOn(List<DebtEntry> list) {
        return list.stream().map(e -> e.getAmount().subtract(e.getAmountPaid())).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Pays the amount over the debts oldest first, each taking at most what it still owes. */
    private void spread(List<DebtEntry> debts, BigDecimal amount, LocalDate paidOn, String note, AuthUser caller) {
        BigDecimal left = amount;
        for (DebtEntry e : debts) {
            BigDecimal share = left.min(e.getAmount().subtract(e.getAmountPaid()));
            if (share.signum() > 0) {
                savePayment(e, share, paidOn, note, caller);
                left = left.subtract(share);
            }
        }
    }

    /** One click: pays whatever is left on the entry, today. */
    @Transactional
    public DebtResponse payRemaining(Long trackerId, Long entryId, AuthUser caller) {
        requireWritableDebt(trackerId, caller);
        DebtEntry e = load(trackerId, entryId);
        BigDecimal remaining = e.getAmount().subtract(e.getAmountPaid());
        if (remaining.signum() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ALREADY_PAID", "This debt is already paid.");
        }
        savePayment(e, remaining, LocalDate.now(clock), null, caller);
        return build(trackerId, caller);
    }

    /** A payment entered by mistake stops counting. The entry reopens if it was marked paid. */
    @Transactional
    public DebtResponse voidPayment(Long trackerId, Long entryId, Long paymentId, AuthUser caller) {
        requireWritableDebt(trackerId, caller);
        DebtEntry e = load(trackerId, entryId);
        DebtPayment p = paymentRepository.findByIdAndEntryId(paymentId, entryId)
                .filter(x -> x.getVoidedAt() == null)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Payment not found."));
        p.setVoidedAt(LocalDateTime.now(clock));
        paymentRepository.save(p);
        recompute(e, caller.id());
        return build(trackerId, caller);
    }

    // ---- helpers ----

    private void savePayment(DebtEntry e, BigDecimal amount, LocalDate paidOn, String note, AuthUser caller) {
        DebtPayment p = new DebtPayment();
        p.setEntryId(e.getId());
        p.setAmount(amount);
        p.setPaidOn(paidOn);
        p.setNote(blankToNull(note));
        p.setRecordedBy(caller.id());
        p.setCreatedAt(LocalDateTime.now(clock));
        paymentRepository.save(p);
        recompute(e, caller.id());
    }

    /** Paid is the sum of the payments that were not voided. The status follows from it. */
    private void recompute(DebtEntry e, Long userId) {
        List<DebtPayment> payments = paymentRepository.findAllByEntryIdAndVoidedAtIsNull(e.getId());
        BigDecimal paid = payments.stream().map(DebtPayment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        e.setAmountPaid(paid);
        e.setStatus(statusFor(e.getAmount(), paid));
        e.setPaidOn(e.getStatus() == DebtStatus.PAID
                ? payments.stream().map(DebtPayment::getPaidOn).max(Comparator.naturalOrder()).orElse(null) : null);
        e.setUpdatedBy(userId);
        e.setUpdatedAt(LocalDateTime.now(clock));
        entryRepository.save(e);
    }

    static DebtStatus statusFor(BigDecimal amount, BigDecimal paid) {
        if (paid.compareTo(amount) >= 0) {
            return DebtStatus.PAID;
        }
        return paid.signum() > 0 ? DebtStatus.PARTIAL : DebtStatus.UNPAID;
    }

    /** A debt between members names both, they are different people, and both are on the tracker. Neither is also fine (an older style debt). */
    private void requireParties(Long trackerId, Long lenderId, Long borrowerId) {
        if (lenderId == null && borrowerId == null) {
            return;
        }
        if (lenderId == null || borrowerId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PARTIES_REQUIRED", "Choose who lent it and who owes it.");
        }
        if (lenderId.equals(borrowerId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SAME_PERSON", "The person who lent it and the person who owes it must be different.");
        }
        if (!memberService.isMember(trackerId, lenderId) || !memberService.isMember(trackerId, borrowerId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_A_MEMBER", "Both people must be members of this tracker.");
        }
    }

    private DebtResponse build(Long trackerId, AuthUser caller) {
        Map<Long, String> names = memberService.list(trackerId, caller).stream()
                .collect(Collectors.toMap(m -> m.userId(), m -> m.displayName(), (a, b) -> a));
        List<DebtEntry> entries = entryRepository.findAllByTrackerIdAndDeletedAtIsNullOrderByEntryDateDescIdDesc(trackerId);
        Map<Long, List<DebtPayment>> payments = entries.isEmpty() ? Map.of()
                : paymentRepository.findAllByEntryIdInAndVoidedAtIsNullOrderByPaidOnDescIdDesc(
                        entries.stream().map(DebtEntry::getId).toList()).stream().collect(Collectors.groupingBy(DebtPayment::getEntryId));
        LocalDate today = LocalDate.now(clock);
        List<Entry> rows = entries.stream().map(e -> new Entry(e.getId(), e.getTitle(), e.getAmount(), e.getTotalAmount(), e.getAmountPaid(),
                e.getAmount().subtract(e.getAmountPaid()), e.getEntryDate(), e.getDueDate(), e.getStatus(),
                e.getStatus() != DebtStatus.PAID && e.getDueDate() != null && e.getDueDate().isBefore(today), e.getPaidOn(), e.getNote(),
                payments.getOrDefault(e.getId(), List.of()).stream().map(p -> new Payment(p.getId(), p.getAmount(), p.getPaidOn(), p.getNote())).toList(),
                e.getLenderId(), names.get(e.getLenderId()), e.getBorrowerId(), names.get(e.getBorrowerId())))
                .sorted(Comparator.comparing((Entry r) -> r.status() == DebtStatus.PAID)
                        .thenComparing(Entry::dueDate, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        return new DebtResponse(summarize(rows, caller.id()), rows);
    }

    static Summary summarize(List<Entry> rows, Long me) {
        BigDecimal total = rows.stream().map(Entry::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paid = rows.stream().map(Entry::amountPaid).reduce(BigDecimal.ZERO, BigDecimal::add);
        int open = (int) rows.stream().filter(r -> r.status() != DebtStatus.PAID).count();
        int overdue = (int) rows.stream().filter(Entry::overdue).count();
        BigDecimal owedToMe = rows.stream().filter(r -> me.equals(r.lenderId())).map(Entry::remaining).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal iOwe = rows.stream().filter(r -> me.equals(r.borrowerId())).map(Entry::remaining).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Summary(total, paid, total.subtract(paid), open, overdue, owedToMe, iOwe);
    }

    private DebtEntry load(Long trackerId, Long entryId) {
        return entryRepository.findByIdAndTrackerIdAndDeletedAtIsNull(entryId, trackerId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Debt not found."));
    }

    private void requireWritableDebt(Long trackerId, AuthUser caller) {
        memberService.requireWrite(trackerId, caller);
        trackerService.requireType(trackerId, TrackerType.DEBT);
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}

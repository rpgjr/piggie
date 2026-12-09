package com.rpgjr.piggie.service.debt;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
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
        return build(trackerId);
    }

    @Transactional
    public DebtResponse addEntry(Long trackerId, DebtEntryRequest request, AuthUser caller) {
        requireWritableDebt(trackerId, caller);
        if (request.dueDate() != null && request.dueDate().isBefore(request.entryDate())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DUE_DATE", "The due date cannot come before the date of the debt.");
        }
        DebtEntry e = new DebtEntry();
        e.setTrackerId(trackerId);
        e.setTitle(request.title().trim());
        e.setAmount(request.amount());
        e.setEntryDate(request.entryDate());
        e.setDueDate(request.dueDate());
        e.setNote(blankToNull(request.note()));
        e.setCreatedBy(caller.id());
        LocalDateTime now = LocalDateTime.now(clock);
        e.setCreatedAt(now);
        e.setUpdatedAt(now);
        entryRepository.save(e);
        return build(trackerId);
    }

    @Transactional
    public DebtResponse deleteEntry(Long trackerId, Long entryId, AuthUser caller) {
        requireWritableDebt(trackerId, caller);
        DebtEntry e = load(trackerId, entryId);
        e.setDeletedAt(LocalDateTime.now(clock));
        e.setUpdatedBy(caller.id());
        entryRepository.save(e);
        return build(trackerId);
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
        return build(trackerId);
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
        return build(trackerId);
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
        return build(trackerId);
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

    private DebtResponse build(Long trackerId) {
        List<DebtEntry> entries = entryRepository.findAllByTrackerIdAndDeletedAtIsNullOrderByEntryDateDescIdDesc(trackerId);
        Map<Long, List<DebtPayment>> payments = entries.isEmpty() ? Map.of()
                : paymentRepository.findAllByEntryIdInAndVoidedAtIsNullOrderByPaidOnDescIdDesc(
                        entries.stream().map(DebtEntry::getId).toList()).stream().collect(Collectors.groupingBy(DebtPayment::getEntryId));
        LocalDate today = LocalDate.now(clock);
        List<Entry> rows = entries.stream().map(e -> new Entry(e.getId(), e.getTitle(), e.getAmount(), e.getAmountPaid(),
                e.getAmount().subtract(e.getAmountPaid()), e.getEntryDate(), e.getDueDate(), e.getStatus(),
                e.getStatus() != DebtStatus.PAID && e.getDueDate() != null && e.getDueDate().isBefore(today), e.getPaidOn(), e.getNote(),
                payments.getOrDefault(e.getId(), List.of()).stream().map(p -> new Payment(p.getId(), p.getAmount(), p.getPaidOn(), p.getNote())).toList()))
                .sorted(Comparator.comparing((Entry r) -> r.status() == DebtStatus.PAID)
                        .thenComparing(Entry::dueDate, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        return new DebtResponse(summarize(rows), rows);
    }

    static Summary summarize(List<Entry> rows) {
        BigDecimal total = rows.stream().map(Entry::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paid = rows.stream().map(Entry::amountPaid).reduce(BigDecimal.ZERO, BigDecimal::add);
        int open = (int) rows.stream().filter(r -> r.status() != DebtStatus.PAID).count();
        int overdue = (int) rows.stream().filter(Entry::overdue).count();
        return new Summary(total, paid, total.subtract(paid), open, overdue);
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

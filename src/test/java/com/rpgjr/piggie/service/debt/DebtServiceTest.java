package com.rpgjr.piggie.service.debt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.rpgjr.piggie.TestSupport;
import com.rpgjr.piggie.enums.DebtStatus;
import com.rpgjr.piggie.enums.Role;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.debt.DebtEntryRequest;
import com.rpgjr.piggie.model.dto.debt.DebtPaymentRequest;
import com.rpgjr.piggie.model.dto.debt.DebtResponse;
import com.rpgjr.piggie.model.dto.debt.DebtSettleRequest;
import com.rpgjr.piggie.model.entity.debt.DebtEntry;
import com.rpgjr.piggie.model.entity.debt.DebtPayment;
import com.rpgjr.piggie.repository.debt.DebtEntryRepository;
import com.rpgjr.piggie.repository.debt.DebtPaymentRepository;
import com.rpgjr.piggie.service.tracker.TrackerMemberService;
import com.rpgjr.piggie.service.tracker.TrackerService;

class DebtServiceTest {

    private TrackerMemberService members;
    private static final AuthUser ROD = new AuthUser(1L, "rod", Role.CREATOR, false);

    private final List<DebtEntry> entries = new ArrayList<>();
    private final List<DebtPayment> payments = new ArrayList<>();
    private DebtService service;

    @BeforeEach
    void setUp() {
        DebtEntryRepository entryRepo = mock(DebtEntryRepository.class);
        DebtPaymentRepository paymentRepo = mock(DebtPaymentRepository.class);
        service = new DebtService(entryRepo, paymentRepo, members = mock(TrackerMemberService.class), mock(TrackerService.class),
                TestSupport.clockAt("2026-12-08T00:00:00Z"));
        when(entryRepo.save(any(DebtEntry.class))).thenAnswer(i -> {
            DebtEntry e = i.getArgument(0);
            if (e.getId() == null) {
                e.setId(100L + entries.size());
                entries.add(e);
            }
            return e;
        });
        when(entryRepo.findAllByTrackerIdAndDeletedAtIsNullOrderByEntryDateDescIdDesc(5L))
                .thenAnswer(i -> entries.stream().filter(e -> e.getDeletedAt() == null).toList());
        when(entryRepo.findByIdAndTrackerIdAndDeletedAtIsNull(any(), any()))
                .thenAnswer(i -> entries.stream().filter(e -> e.getId().equals(i.getArgument(0)) && e.getDeletedAt() == null).findFirst());
        when(paymentRepo.save(any(DebtPayment.class))).thenAnswer(i -> {
            DebtPayment p = i.getArgument(0);
            if (p.getId() == null) {
                p.setId(500L + payments.size());
                payments.add(p);
            }
            return p;
        });
        when(paymentRepo.findAllByEntryIdAndVoidedAtIsNull(any())).thenAnswer(i -> payments.stream()
                .filter(p -> p.getEntryId().equals(i.getArgument(0)) && p.getVoidedAt() == null).toList());
        when(paymentRepo.findAllByEntryIdInAndVoidedAtIsNullOrderByPaidOnDescIdDesc(any())).thenAnswer(i -> payments.stream()
                .filter(p -> p.getVoidedAt() == null).toList());
        when(paymentRepo.findByIdAndEntryId(any(), any())).thenAnswer(i -> payments.stream()
                .filter(p -> p.getId().equals(i.getArgument(0)) && p.getEntryId().equals(i.getArgument(1))).findFirst());
    }

    private Long addDebt(String amount, LocalDate due) {
        service.addEntry(5L, new DebtEntryRequest("Borrowed for rent", new BigDecimal(amount), LocalDate.of(2026, 12, 1), due, null), ROD);
        return entries.get(entries.size() - 1).getId();
    }

    @Test
    void aNewDebtIsUnpaidWithEverythingLeft() {
        addDebt("5000", null);

        DebtResponse r = service.list(5L, ROD);

        assertThat(r.entries()).hasSize(1);
        assertThat(r.entries().get(0).status()).isEqualTo(DebtStatus.UNPAID);
        assertThat(r.summary().remaining()).isEqualByComparingTo("5000");
    }

    @Test
    void aPartPaymentMakesItPartialAndTheRestMakesItPaid() {
        Long id = addDebt("5000", null);

        DebtResponse partial = service.addPayment(5L, id, new DebtPaymentRequest(new BigDecimal("2000"), LocalDate.of(2026, 12, 5), null), ROD);
        assertThat(partial.entries().get(0).status()).isEqualTo(DebtStatus.PARTIAL);
        assertThat(partial.summary().remaining()).isEqualByComparingTo("3000");

        DebtResponse paid = service.payRemaining(5L, id, ROD);
        assertThat(paid.entries().get(0).status()).isEqualTo(DebtStatus.PAID);
        assertThat(paid.summary().remaining()).isEqualByComparingTo("0");
        assertThat(paid.entries().get(0).paidOn()).isEqualTo(LocalDate.of(2026, 12, 8));
    }

    @Test
    void youCannotPayMoreThanIsLeft() {
        Long id = addDebt("1000", null);

        assertThatThrownBy(() -> service.addPayment(5L, id, new DebtPaymentRequest(new BigDecimal("1000.01"), LocalDate.of(2026, 12, 5), null), ROD))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("OVER_PAYMENT");
    }

    @Test
    void aVoidedPaymentReopensThePaidDebt() {
        Long id = addDebt("1000", null);
        service.payRemaining(5L, id, ROD);
        Long paymentId = payments.get(0).getId();

        DebtResponse reopened = service.voidPayment(5L, id, paymentId, ROD);

        assertThat(reopened.entries().get(0).status()).isEqualTo(DebtStatus.UNPAID);
        assertThat(reopened.summary().remaining()).isEqualByComparingTo("1000");
    }

    @Test
    void aDebtPastItsDueDateIsOverdueUntilPaid() {
        Long id = addDebt("1000", LocalDate.of(2026, 12, 5));

        assertThat(service.list(5L, ROD).summary().overdueCount()).isEqualTo(1);
        service.payRemaining(5L, id, ROD);
        assertThat(service.list(5L, ROD).summary().overdueCount()).isZero();
    }

    @Test
    void theDueDateCannotComeBeforeTheDebt() {
        assertThatThrownBy(() -> service.addEntry(5L,
                new DebtEntryRequest("x", BigDecimal.TEN, LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 1), null), ROD))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void aDebtBetweenMembersCountsOwedToTheLenderAndOwedByTheBorrower() {
        when(members.isMember(5L, 1L)).thenReturn(true);
        when(members.isMember(5L, 2L)).thenReturn(true);
        service.addEntry(5L, new DebtEntryRequest("Dinner", new BigDecimal("800"), LocalDate.of(2026, 12, 1), null, null, ROD.id(), 2L), ROD);

        DebtResponse mine = service.list(5L, ROD);

        assertThat(mine.summary().owedToMe()).isEqualByComparingTo("800");
        assertThat(mine.summary().iOwe()).isEqualByComparingTo("0");
    }

    @Test
    void aSplitDebtKeepsTheWholeBillAndOnlyOwesTheShare() {
        when(members.isMember(5L, 1L)).thenReturn(true);
        when(members.isMember(5L, 2L)).thenReturn(true);
        service.addEntry(5L, new DebtEntryRequest("Dinner", new BigDecimal("399"), LocalDate.of(2026, 12, 1), null, null, 2L, ROD.id(), new BigDecimal("1200")), ROD);

        DebtResponse.Entry entry = service.list(5L, ROD).entries().get(0);

        assertThat(entry.totalAmount()).isEqualByComparingTo("1200");
        assertThat(entry.amount()).isEqualByComparingTo("399");
        assertThatThrownBy(() -> service.addEntry(5L, new DebtEntryRequest("Bad", new BigDecimal("500"), LocalDate.of(2026, 12, 1), null, null, 2L, ROD.id(), new BigDecimal("400")), ROD))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void aDebtNeedsTwoDifferentMembers() {
        when(members.isMember(any(), any())).thenReturn(true);

        assertThatThrownBy(() -> service.addEntry(5L, new DebtEntryRequest("x", BigDecimal.TEN, LocalDate.of(2026, 12, 1), null, null, 2L, 2L), ROD))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.addEntry(5L, new DebtEntryRequest("x", BigDecimal.TEN, LocalDate.of(2026, 12, 1), null, null, 2L, null), ROD))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void editingChangesTheDebtButNotBelowWhatIsPaid() {
        Long id = addDebt("5000", null);
        service.addPayment(5L, id, new DebtPaymentRequest(new BigDecimal("2000"), LocalDate.of(2026, 12, 5), null), ROD);

        DebtResponse edited = service.updateEntry(5L, id, new DebtEntryRequest("Rent", new BigDecimal("2000"), LocalDate.of(2026, 12, 1), null, null), ROD);

        assertThat(edited.entries().get(0).title()).isEqualTo("Rent");
        assertThat(edited.entries().get(0).status()).isEqualTo(DebtStatus.PAID);
        assertThatThrownBy(() -> service.updateEntry(5L, id, new DebtEntryRequest("Rent", new BigDecimal("1000"), LocalDate.of(2026, 12, 1), null, null), ROD))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void settlingSpreadsOnePaymentOldestFirstAndLeavesTheRestOpen() {
        service.addEntry(5L, new DebtEntryRequest("Old", new BigDecimal("1000"), LocalDate.of(2026, 11, 1), null, null), ROD);
        Long first = entries.get(entries.size() - 1).getId();
        service.addEntry(5L, new DebtEntryRequest("New", new BigDecimal("2500"), LocalDate.of(2026, 12, 1), null, null), ROD);
        Long second = entries.get(entries.size() - 1).getId();

        DebtResponse r = service.settle(5L, new DebtSettleRequest(java.util.List.of(second, first), new BigDecimal("3000"), LocalDate.of(2026, 12, 8), null), ROD);

        assertThat(r.entries().stream().filter(e -> e.id().equals(first)).findFirst().orElseThrow().status()).isEqualTo(DebtStatus.PAID);
        DebtResponse.Entry newer = r.entries().stream().filter(e -> e.id().equals(second)).findFirst().orElseThrow();
        assertThat(newer.amountPaid()).isEqualByComparingTo("2000");
        assertThat(newer.remaining()).isEqualByComparingTo("500");
        assertThatThrownBy(() -> service.settle(5L, new DebtSettleRequest(java.util.List.of(second), new BigDecimal("501"), LocalDate.of(2026, 12, 8), null), ROD))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void offsettingCancelsTheSameAmountOnBothSides() {
        when(members.isMember(any(), any())).thenReturn(true);
        service.addEntry(5L, new DebtEntryRequest("Mine", new BigDecimal("300"), LocalDate.of(2026, 12, 1), null, null, 2L, ROD.id()), ROD);
        Long iOwe = entries.get(entries.size() - 1).getId();
        service.addEntry(5L, new DebtEntryRequest("Hers", new BigDecimal("1000"), LocalDate.of(2026, 12, 2), null, null, ROD.id(), 2L), ROD);
        Long owedToMe = entries.get(entries.size() - 1).getId();

        DebtResponse r = service.offset(5L, new DebtSettleRequest(java.util.List.of(iOwe, owedToMe), new BigDecimal("300"), LocalDate.of(2026, 12, 8), null), ROD);

        assertThat(r.entries().stream().filter(e -> e.id().equals(iOwe)).findFirst().orElseThrow().status()).isEqualTo(DebtStatus.PAID);
        assertThat(r.entries().stream().filter(e -> e.id().equals(owedToMe)).findFirst().orElseThrow().remaining()).isEqualByComparingTo("700");
        assertThatThrownBy(() -> service.offset(5L, new DebtSettleRequest(java.util.List.of(owedToMe), new BigDecimal("10"), LocalDate.of(2026, 12, 8), null), ROD))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void deletingHidesTheDebt() {
        Long id = addDebt("1000", null);

        service.deleteEntry(5L, id, ROD);

        assertThat(service.list(5L, ROD).entries()).isEmpty();
        assertThat(Optional.of(entries.get(0).getDeletedAt())).isPresent();
    }
}

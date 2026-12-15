package com.rpgjr.piggie.service.subscription;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rpgjr.piggie.enums.BillingCycle;
import com.rpgjr.piggie.enums.SubscriptionStatus;
import com.rpgjr.piggie.enums.TrackerType;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.subscription.StatusRequest;
import com.rpgjr.piggie.model.dto.subscription.SubscriptionRequest;
import com.rpgjr.piggie.model.dto.subscription.SubscriptionsResponse;
import com.rpgjr.piggie.model.dto.subscription.SubscriptionsResponse.Item;
import com.rpgjr.piggie.model.dto.subscription.SubscriptionsResponse.Payment;
import com.rpgjr.piggie.model.entity.subscription.Subscription;
import com.rpgjr.piggie.model.entity.subscription.SubscriptionPayment;
import com.rpgjr.piggie.repository.subscription.SubscriptionPaymentRepository;
import com.rpgjr.piggie.repository.subscription.SubscriptionRepository;
import com.rpgjr.piggie.service.tracker.TrackerMemberService;
import com.rpgjr.piggie.service.tracker.TrackerService;

import lombok.RequiredArgsConstructor;

/** Recurring services: what they cost per month, when each is next due, and marking one paid. */
@Service
@RequiredArgsConstructor
public class SubscriptionService {

    private final SubscriptionRepository subscriptionRepository;
    private final SubscriptionPaymentRepository paymentRepository;
    private final TrackerMemberService memberService;
    private final TrackerService trackerService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public SubscriptionsResponse list(Long trackerId, AuthUser caller) {
        memberService.requireMember(trackerId, caller);
        trackerService.requireType(trackerId, TrackerType.SUBSCRIPTION);
        return build(trackerId);
    }

    @Transactional
    public SubscriptionsResponse add(Long trackerId, SubscriptionRequest request, AuthUser caller) {
        requireWritable(trackerId, caller);
        Subscription s = new Subscription();
        s.setTrackerId(trackerId);
        apply(s, request);
        s.setStartedOn(LocalDate.now(clock));
        s.setCreatedBy(caller.id());
        s.setCreatedAt(LocalDateTime.now(clock));
        subscriptionRepository.save(s);
        return build(trackerId);
    }

    @Transactional
    public SubscriptionsResponse update(Long trackerId, Long id, SubscriptionRequest request, AuthUser caller) {
        requireWritable(trackerId, caller);
        Subscription s = load(trackerId, id);
        apply(s, request);
        subscriptionRepository.save(s);
        return build(trackerId);
    }

    /** The bill was paid: the next due date moves forward by one cycle. */
    @Transactional
    public SubscriptionsResponse markPaid(Long trackerId, Long id, AuthUser caller) {
        requireWritable(trackerId, caller);
        Subscription s = load(trackerId, id);
        if (s.getStatus() != SubscriptionStatus.ACTIVE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_ACTIVE", "Resume the subscription before marking a payment.");
        }
        SubscriptionPayment payment = new SubscriptionPayment();
        payment.setSubscriptionId(s.getId());
        payment.setDueDate(s.getNextDueDate());
        payment.setAmount(s.getAmount());
        payment.setPaidOn(LocalDate.now(clock));
        payment.setPaidBy(caller.id());
        payment.setCreatedAt(LocalDateTime.now(clock));
        paymentRepository.save(payment);
        s.setNextDueDate(next(s.getNextDueDate(), s.getBillingCycle()));
        s.setPaidBy(caller.id());
        subscriptionRepository.save(s);
        return build(trackerId);
    }

    /** Takes back the latest payment, for one marked by mistake. The due date goes back to the one it covered. */
    @Transactional
    public SubscriptionsResponse undoPayment(Long trackerId, Long id, Long paymentId, AuthUser caller) {
        requireWritable(trackerId, caller);
        Subscription s = load(trackerId, id);
        SubscriptionPayment payment = paymentRepository.findByIdAndSubscriptionId(paymentId, id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Payment not found."));
        SubscriptionPayment latest = paymentRepository.findFirstBySubscriptionIdOrderByDueDateDescIdDesc(id).orElse(payment);
        if (!latest.getId().equals(payment.getId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_LATEST", "Undo the latest payment first.");
        }
        s.setNextDueDate(payment.getDueDate());
        subscriptionRepository.save(s);
        paymentRepository.delete(payment);
        return build(trackerId);
    }

    @Transactional
    public SubscriptionsResponse setStatus(Long trackerId, Long id, StatusRequest request, AuthUser caller) {
        requireWritable(trackerId, caller);
        Subscription s = load(trackerId, id);
        s.setStatus(request.status());
        s.setCancelledOn(request.status() == SubscriptionStatus.CANCELLED ? LocalDate.now(clock) : null);
        subscriptionRepository.save(s);
        return build(trackerId);
    }

    // ---- helpers ----

    static LocalDate next(LocalDate from, BillingCycle cycle) {
        return switch (cycle) {
            case WEEKLY -> from.plusWeeks(1);
            case MONTHLY -> from.plusMonths(1);
            case YEARLY -> from.plusYears(1);
        };
    }

    /** What one payment costs per month: weekly times 52 over 12, yearly over 12. */
    static BigDecimal monthlyCost(BigDecimal amount, BillingCycle cycle) {
        return switch (cycle) {
            case WEEKLY -> amount.multiply(BigDecimal.valueOf(52)).divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
            case MONTHLY -> amount;
            case YEARLY -> amount.divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
        };
    }

    private SubscriptionsResponse build(Long trackerId) {
        LocalDate today = LocalDate.now(clock);
        List<Subscription> subs = subscriptionRepository.findAllByTrackerIdOrderByNextDueDateAsc(trackerId);
        Map<Long, List<Payment>> payments = subs.isEmpty() ? Map.of()
                : paymentRepository.findAllBySubscriptionIdInOrderByDueDateDescIdDesc(subs.stream().map(Subscription::getId).toList()).stream()
                        .collect(Collectors.groupingBy(SubscriptionPayment::getSubscriptionId,
                                Collectors.mapping(p -> new Payment(p.getId(), p.getDueDate(), p.getAmount(), p.getPaidOn()), Collectors.toList())));
        List<Item> items = subs.stream()
                .map(s -> new Item(s.getId(), s.getName(), s.getAmount(), s.getBillingCycle(),
                        monthlyCost(s.getAmount(), s.getBillingCycle()), s.getNextDueDate(),
                        ChronoUnit.DAYS.between(today, s.getNextDueDate()),
                        s.getStatus() == SubscriptionStatus.ACTIVE && s.getNextDueDate().isBefore(today), s.getStatus(), s.getStartedOn(),
                        payments.getOrDefault(s.getId(), List.of())))
                .sorted(Comparator.comparing((Item i) -> i.status() != SubscriptionStatus.ACTIVE).thenComparing(Item::nextDueDate))
                .toList();
        return summarize(items);
    }

    static SubscriptionsResponse summarize(List<Item> items) {
        List<Item> active = items.stream().filter(i -> i.status() == SubscriptionStatus.ACTIVE).toList();
        BigDecimal monthly = active.stream().map(Item::monthlyCost).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new SubscriptionsResponse(monthly, monthly.multiply(BigDecimal.valueOf(12)), active.size(), items);
    }

    private static void apply(Subscription s, SubscriptionRequest r) {
        s.setName(r.name().trim());
        s.setAmount(r.amount());
        s.setBillingCycle(r.billingCycle());
        s.setNextDueDate(r.nextDueDate());
    }

    private Subscription load(Long trackerId, Long id) {
        return subscriptionRepository.findByIdAndTrackerId(id, trackerId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Subscription not found."));
    }

    private void requireWritable(Long trackerId, AuthUser caller) {
        memberService.requireWrite(trackerId, caller);
        trackerService.requireType(trackerId, TrackerType.SUBSCRIPTION);
    }
}

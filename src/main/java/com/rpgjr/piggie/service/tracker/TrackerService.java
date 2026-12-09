package com.rpgjr.piggie.service.tracker;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rpgjr.piggie.enums.DebtDirection;
import com.rpgjr.piggie.enums.Role;
import com.rpgjr.piggie.enums.TrackerRole;
import com.rpgjr.piggie.enums.TrackerScope;
import com.rpgjr.piggie.enums.TrackerType;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.tracker.CreateTrackerRequest;
import com.rpgjr.piggie.model.dto.tracker.TrackerResponse;
import com.rpgjr.piggie.model.dto.tracker.UpdateTrackerRequest;
import com.rpgjr.piggie.model.entity.tracker.Tracker;
import com.rpgjr.piggie.repository.tracker.TrackerRepository;

import lombok.RequiredArgsConstructor;

/** Create, list, edit and archive trackers. Membership and access checks live in TrackerMemberService. */
@Service
@RequiredArgsConstructor
public class TrackerService {

    private static final int DEFAULT_CUTOFF_1 = 15;
    private static final int DEFAULT_CUTOFF_2 = 30;

    private final TrackerRepository trackerRepository;
    private final TrackerMemberService memberService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<TrackerResponse> list(AuthUser caller, boolean archived) {
        Map<Long, TrackerRole> roles = memberService.rolesOf(caller.id());
        return trackerRepository.findForMember(caller.id(), archived).stream()
                .map(t -> toResponse(t, roles.get(t.getId()), caller))
                .toList();
    }

    @Transactional(readOnly = true)
    public TrackerResponse get(Long id, AuthUser caller) {
        TrackerRole role = memberService.requireMember(id, caller);
        return toResponse(load(id), role, caller);
    }

    /** For other services that need to know what kind of tracker an id is. */
    @Transactional(readOnly = true)
    public TrackerType typeOf(Long id) {
        return load(id).getType();
    }

    @Transactional
    public TrackerResponse create(CreateTrackerRequest request, AuthUser caller) {
        if (caller.role() != Role.CREATOR) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_A_CREATOR", "Your account cannot create trackers.");
        }
        Tracker tracker = new Tracker();
        tracker.setOwnerId(caller.id());
        tracker.setName(request.name().trim());
        tracker.setType(request.type());
        tracker.setScope(TrackerScope.PERSONAL);
        tracker.setDescription(blankToNull(request.description()));
        applyTypeFields(tracker, request);
        LocalDateTime now = LocalDateTime.now(clock);
        tracker.setCreatedAt(now);
        tracker.setUpdatedAt(now);
        trackerRepository.save(tracker);
        memberService.addOwner(tracker.getId(), caller.id());
        return toResponse(tracker, TrackerRole.OWNER, caller);
    }

    @Transactional
    public TrackerResponse update(Long id, UpdateTrackerRequest request, AuthUser caller) {
        memberService.requireOwner(id, caller);
        Tracker tracker = load(id);
        if (request.name() != null) {
            tracker.setName(request.name().trim());
        }
        if (request.description() != null) {
            tracker.setDescription(blankToNull(request.description()));
        }
        if (tracker.getType() == TrackerType.BUDGET
                && (request.cutoffDay1() != null || request.cutoffDay2() != null)) {
            int day1 = request.cutoffDay1() != null ? request.cutoffDay1() : tracker.getCutoffDay1();
            int day2 = request.cutoffDay2() != null ? request.cutoffDay2() : tracker.getCutoffDay2();
            requireCutoffOrder(day1, day2);
            tracker.setCutoffDay1(day1);
            tracker.setCutoffDay2(day2);
        }
        if (tracker.getType() == TrackerType.DEBT && request.counterpartyName() != null) {
            if (request.counterpartyName().isBlank()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "COUNTERPARTY_REQUIRED", "Enter who the debt is with.");
            }
            tracker.setCounterpartyName(request.counterpartyName().trim());
        }
        tracker.setUpdatedAt(LocalDateTime.now(clock));
        trackerRepository.save(tracker);
        return toResponse(tracker, TrackerRole.OWNER, caller);
    }

    @Transactional
    public TrackerResponse archive(Long id, AuthUser caller) {
        return setArchived(id, caller, LocalDateTime.now(clock));
    }

    @Transactional
    public TrackerResponse restore(Long id, AuthUser caller) {
        return setArchived(id, caller, null);
    }

    // ---- helpers ----

    private TrackerResponse setArchived(Long id, AuthUser caller, LocalDateTime archivedAt) {
        memberService.requireOwner(id, caller);
        Tracker tracker = load(id);
        tracker.setArchivedAt(archivedAt);
        tracker.setUpdatedAt(LocalDateTime.now(clock));
        trackerRepository.save(tracker);
        return toResponse(tracker, TrackerRole.OWNER, caller);
    }

    private Tracker load(Long id) {
        return trackerRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Tracker not found."));
    }

    private static void applyTypeFields(Tracker tracker, CreateTrackerRequest request) {
        switch (request.type()) {
            case BUDGET -> {
                int day1 = request.cutoffDay1() != null ? request.cutoffDay1() : DEFAULT_CUTOFF_1;
                int day2 = request.cutoffDay2() != null ? request.cutoffDay2() : DEFAULT_CUTOFF_2;
                requireCutoffOrder(day1, day2);
                tracker.setCutoffDay1(day1);
                tracker.setCutoffDay2(day2);
            }
            case DEBT -> {
                DebtDirection direction = request.debtDirection();
                String counterparty = blankToNull(request.counterpartyName());
                if (direction == null || counterparty == null) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "DEBT_DETAILS_REQUIRED",
                            "A debt tracker needs a direction and who it is with.");
                }
                tracker.setDebtDirection(direction);
                tracker.setCounterpartyName(counterparty);
            }
            default -> {
            }
        }
    }

    private static void requireCutoffOrder(int day1, int day2) {
        if (day1 >= day2) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CUTOFF", "The first cutoff day must come before the second.");
        }
    }

    private TrackerResponse toResponse(Tracker t, TrackerRole role, AuthUser caller) {
        return new TrackerResponse(t.getId(), t.getName(), t.getType(), t.getScope(), t.getDescription(),
                t.getCutoffDay1(), t.getCutoffDay2(), t.getDebtDirection(), t.getCounterpartyName(),
                t.getOwnerId(), role, memberService.canWrite(role, caller), t.getArchivedAt() != null,
                t.getCreatedAt());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}

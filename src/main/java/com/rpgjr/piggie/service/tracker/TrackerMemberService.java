package com.rpgjr.piggie.service.tracker;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rpgjr.piggie.enums.Role;
import com.rpgjr.piggie.enums.TrackerRole;
import com.rpgjr.piggie.enums.TrackerScope;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.tracker.AddMemberRequest;
import com.rpgjr.piggie.model.dto.tracker.MemberResponse;
import com.rpgjr.piggie.model.dto.tracker.UpdateMemberRequest;
import com.rpgjr.piggie.model.entity.tracker.Tracker;
import com.rpgjr.piggie.model.entity.tracker.TrackerMember;
import com.rpgjr.piggie.model.entity.user.User;
import com.rpgjr.piggie.repository.tracker.TrackerMemberRepository;
import com.rpgjr.piggie.repository.tracker.TrackerRepository;
import com.rpgjr.piggie.service.user.UserService;

import lombok.RequiredArgsConstructor;

/**
 * Who can open a tracker, and the access checks every tracker feature shares.
 * A person who is not a member gets 404, so a tracker id never confirms that it exists.
 */
@Service
@RequiredArgsConstructor
public class TrackerMemberService {

    private final TrackerMemberRepository memberRepository;
    private final TrackerRepository trackerRepository;
    private final UserService userService;
    private final Clock clock;

    // ---- access checks ----

    /** The caller's role in the tracker, or 404 when they are not a member. */
    public TrackerRole requireMember(Long trackerId, AuthUser user) {
        return memberRepository.findByTrackerIdAndUserId(trackerId, user.id())
                .map(TrackerMember::getRole)
                .orElseThrow(TrackerMemberService::notFound);
    }

    /** Whether this person is on the tracker. */
    @Transactional(readOnly = true)
    public boolean isMember(Long trackerId, Long userId) {
        return memberRepository.findByTrackerIdAndUserId(trackerId, userId).isPresent();
    }

    /** Owner or contributor, and not a read-only account. */
    public TrackerRole requireWrite(Long trackerId, AuthUser user) {
        TrackerRole role = requireMember(trackerId, user);
        if (!canWrite(role, user)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "READ_ONLY", "You can only view this tracker.");
        }
        return role;
    }

    public void requireOwner(Long trackerId, AuthUser user) {
        if (requireMember(trackerId, user) != TrackerRole.OWNER) {
            throw new ApiException(HttpStatus.FORBIDDEN, "OWNER_ONLY", "Only the owner can do that.");
        }
    }

    /** The lower of the account role and the tracker role wins. */
    public boolean canWrite(TrackerRole role, AuthUser user) {
        return user.role() == Role.CREATOR && role != TrackerRole.VIEWER;
    }

    /** Tracker id to role for one person, for listing. */
    public Map<Long, TrackerRole> rolesOf(Long userId) {
        return memberRepository.findAllByUserId(userId).stream()
                .collect(Collectors.toMap(TrackerMember::getTrackerId, TrackerMember::getRole));
    }

    // ---- membership ----

    @Transactional
    public void addOwner(Long trackerId, Long userId) {
        saveMember(trackerId, userId, TrackerRole.OWNER, null);
    }

    @Transactional(readOnly = true)
    public List<MemberResponse> list(Long trackerId, AuthUser caller) {
        requireMember(trackerId, caller);
        List<TrackerMember> members = memberRepository.findAllByTrackerIdOrderByCreatedAt(trackerId);
        Map<Long, User> users = members.stream()
                .map(m -> userService.findActiveById(m.getUserId()))
                .flatMap(Optional::stream)
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return members.stream().map(m -> {
            User u = users.get(m.getUserId());
            return new MemberResponse(m.getUserId(),
                    u == null ? "removed" : u.getUsername(),
                    u == null ? "Removed user" : u.getDisplayName(),
                    m.getRole());
        }).toList();
    }

    private static final int INVITABLE_LIMIT = 10;

    /**
     * The people the owner can still invite whose name or username contains the search text: active Piggie accounts that
     * are not on this tracker. Admins hold no trackers. Nothing comes back for an empty search, so the list of accounts
     * is never handed out whole.
     */
    @Transactional(readOnly = true)
    public List<com.rpgjr.piggie.model.dto.tracker.InvitableResponse> invitable(Long trackerId, String query, AuthUser caller) {
        requireOwner(trackerId, caller);
        requireNotLinked(trackerId);
        String q = query == null ? "" : query.trim().toLowerCase();
        if (q.isEmpty()) {
            return List.of();
        }
        java.util.Set<Long> already = memberRepository.findAllByTrackerIdOrderByCreatedAt(trackerId).stream()
                .map(TrackerMember::getUserId).collect(Collectors.toSet());
        return userService.list().stream()
                .filter(u -> u.status() == com.rpgjr.piggie.enums.UserStatus.ACTIVE && u.role() != com.rpgjr.piggie.enums.Role.ADMIN)
                .filter(u -> !already.contains(u.id()))
                .filter(u -> u.username().toLowerCase().contains(q) || u.displayName().toLowerCase().contains(q))
                .limit(INVITABLE_LIMIT)
                .map(u -> new com.rpgjr.piggie.model.dto.tracker.InvitableResponse(u.id(), u.username(), u.displayName())).toList();
    }

    /** Active accounts matching the search, for choosing who a new debt tracker is shared with. Never the caller. */
    @Transactional(readOnly = true)
    public List<com.rpgjr.piggie.model.dto.tracker.InvitableResponse> people(String query, AuthUser caller) {
        String q = query == null ? "" : query.trim().toLowerCase();
        if (q.isEmpty()) {
            return List.of();
        }
        return userService.list().stream()
                .filter(u -> u.status() == com.rpgjr.piggie.enums.UserStatus.ACTIVE && u.role() != com.rpgjr.piggie.enums.Role.ADMIN)
                .filter(u -> !u.id().equals(caller.id()))
                .filter(u -> u.username().toLowerCase().contains(q) || u.displayName().toLowerCase().contains(q))
                .limit(INVITABLE_LIMIT)
                .map(u -> new com.rpgjr.piggie.model.dto.tracker.InvitableResponse(u.id(), u.username(), u.displayName())).toList();
    }

    @Transactional
    public MemberResponse add(Long trackerId, AddMemberRequest request, AuthUser caller) {
        requireOwner(trackerId, caller);
        requireNotLinked(trackerId);
        requireInvitable(request.role());
        User invitee = userService.findActiveByUsername(request.username())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "No user with that username."));
        if (memberRepository.findByTrackerIdAndUserId(trackerId, invitee.getId()).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_MEMBER", "That person is already a member.");
        }
        saveMember(trackerId, invitee.getId(), request.role(), caller.id());
        for (Tracker child : trackerRepository.findAllByParentTrackerId(trackerId)) {
            saveMember(child.getId(), invitee.getId(), request.role(), caller.id());
        }
        setScope(trackerId, TrackerScope.SHARED);
        return new MemberResponse(invitee.getId(), invitee.getUsername(), invitee.getDisplayName(), request.role());
    }

    @Transactional
    public MemberResponse changeRole(Long trackerId, Long userId, UpdateMemberRequest request, AuthUser caller) {
        requireOwner(trackerId, caller);
        requireNotLinked(trackerId);
        requireInvitable(request.role());
        TrackerMember member = memberRepository.findByTrackerIdAndUserId(trackerId, userId)
                .orElseThrow(TrackerMemberService::notFound);
        if (member.getRole() == TrackerRole.OWNER) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "OWNER_FIXED", "The owner's role cannot change.");
        }
        member.setRole(request.role());
        memberRepository.save(member);
        for (Tracker child : trackerRepository.findAllByParentTrackerId(trackerId)) {
            memberRepository.findByTrackerIdAndUserId(child.getId(), userId).ifPresent(m -> {
                m.setRole(request.role());
                memberRepository.save(m);
            });
        }
        User u = userService.findActiveById(userId).orElse(null);
        return new MemberResponse(userId, u == null ? "removed" : u.getUsername(),
                u == null ? "Removed user" : u.getDisplayName(), request.role());
    }

    /** The owner removes anyone else. A member can remove themselves. The owner cannot leave. */
    @Transactional
    public void remove(Long trackerId, Long userId, AuthUser caller) {
        TrackerRole callerRole = requireMember(trackerId, caller);
        requireNotLinked(trackerId);
        if (!caller.id().equals(userId) && callerRole != TrackerRole.OWNER) {
            throw new ApiException(HttpStatus.FORBIDDEN, "OWNER_ONLY", "Only the owner can remove other members.");
        }
        TrackerMember member = memberRepository.findByTrackerIdAndUserId(trackerId, userId)
                .orElseThrow(TrackerMemberService::notFound);
        if (member.getRole() == TrackerRole.OWNER) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "OWNER_FIXED", "The owner cannot be removed.");
        }
        memberRepository.delete(member);
        for (Tracker child : trackerRepository.findAllByParentTrackerId(trackerId)) {
            memberRepository.findByTrackerIdAndUserId(child.getId(), userId).ifPresent(memberRepository::delete);
        }
        if (memberRepository.countByTrackerId(trackerId) <= 1) {
            setScope(trackerId, TrackerScope.PERSONAL);
        }
    }

    /** A new linked Expense tracker starts with the same people and roles as its budget. */
    @Transactional
    public void copyMembers(Long fromTrackerId, Long toTrackerId) {
        for (TrackerMember m : memberRepository.findAllByTrackerIdOrderByCreatedAt(fromTrackerId)) {
            saveMember(toTrackerId, m.getUserId(), m.getRole(), m.getInvitedBy());
        }
    }

    // ---- helpers ----

    /** The members of an Expense tracker follow its budget, so they are changed there. */
    private void requireNotLinked(Long trackerId) {
        Tracker tracker = trackerRepository.findById(trackerId).orElseThrow(TrackerMemberService::notFound);
        if (tracker.getParentTrackerId() != null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MANAGED_BY_BUDGET",
                    "The members of an expense tracker follow its budget. Change them on the budget.");
        }
    }

    private void saveMember(Long trackerId, Long userId, TrackerRole role, Long invitedBy) {
        TrackerMember member = new TrackerMember();
        member.setTrackerId(trackerId);
        member.setUserId(userId);
        member.setRole(role);
        member.setInvitedBy(invitedBy);
        member.setCreatedAt(LocalDateTime.now(clock));
        memberRepository.save(member);
    }

    private void setScope(Long trackerId, TrackerScope scope) {
        Tracker tracker = trackerRepository.findById(trackerId).orElseThrow(TrackerMemberService::notFound);
        tracker.setScope(scope);
        trackerRepository.save(tracker);
        for (Tracker child : trackerRepository.findAllByParentTrackerId(trackerId)) {
            child.setScope(scope);
            trackerRepository.save(child);
        }
    }

    private static void requireInvitable(TrackerRole role) {
        if (role == TrackerRole.OWNER) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ROLE", "Choose Contributor or Viewer.");
        }
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Tracker not found.");
    }
}

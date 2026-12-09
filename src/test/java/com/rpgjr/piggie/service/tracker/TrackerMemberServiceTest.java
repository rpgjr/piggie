package com.rpgjr.piggie.service.tracker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.rpgjr.piggie.TestSupport;
import com.rpgjr.piggie.enums.Role;
import com.rpgjr.piggie.enums.UserStatus;
import com.rpgjr.piggie.enums.TrackerRole;
import com.rpgjr.piggie.enums.TrackerScope;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.tracker.AddMemberRequest;
import com.rpgjr.piggie.model.entity.tracker.Tracker;
import com.rpgjr.piggie.model.entity.tracker.TrackerMember;
import com.rpgjr.piggie.model.entity.user.User;
import com.rpgjr.piggie.repository.tracker.TrackerMemberRepository;
import com.rpgjr.piggie.repository.tracker.TrackerRepository;
import com.rpgjr.piggie.service.user.UserService;

class TrackerMemberServiceTest {

    private static final AuthUser OWNER = new AuthUser(1L, "rod", Role.CREATOR, false);
    private static final AuthUser ANA = new AuthUser(2L, "ana", Role.CREATOR, false);
    private static final AuthUser READ_ONLY = new AuthUser(3L, "view", Role.VIEWER, false);

    private TrackerMemberRepository members;
    private TrackerRepository trackers;
    private UserService users;
    private TrackerMemberService service;

    @BeforeEach
    void setUp() {
        members = mock(TrackerMemberRepository.class);
        trackers = mock(TrackerRepository.class);
        users = mock(UserService.class);
        service = new TrackerMemberService(members, trackers, users, TestSupport.clockAt("2026-12-08T00:00:00Z"));
        when(trackers.findById(org.mockito.ArgumentMatchers.anyLong())).thenReturn(Optional.of(new Tracker()));
    }

    private void member(Long trackerId, AuthUser user, TrackerRole role) {
        TrackerMember m = new TrackerMember();
        m.setTrackerId(trackerId);
        m.setUserId(user.id());
        m.setRole(role);
        when(members.findByTrackerIdAndUserId(trackerId, user.id())).thenReturn(Optional.of(m));
    }

    @Test
    void nonMemberGetsNotFound() {
        when(members.findByTrackerIdAndUserId(10L, 2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.requireMember(10L, ANA))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("NOT_FOUND");
    }

    @Test
    void readOnlyAccountCannotWriteEvenAsContributor() {
        member(10L, READ_ONLY, TrackerRole.CONTRIBUTOR);

        assertThatThrownBy(() -> service.requireWrite(10L, READ_ONLY))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("READ_ONLY");
    }

    @Test
    void contributorCanWriteButNotInvite() {
        member(10L, ANA, TrackerRole.CONTRIBUTOR);

        assertThat(service.requireWrite(10L, ANA)).isEqualTo(TrackerRole.CONTRIBUTOR);
        assertThatThrownBy(() -> service.add(10L, new AddMemberRequest("bob", TrackerRole.VIEWER), ANA))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("OWNER_ONLY");
    }

    @Test
    void inviteMakesTheTrackerShared() {
        member(10L, OWNER, TrackerRole.OWNER);
        User ana = new User();
        ana.setId(2L);
        ana.setUsername("ana");
        ana.setDisplayName("Ana");
        when(users.findActiveByUsername("ana")).thenReturn(Optional.of(ana));
        when(members.findByTrackerIdAndUserId(10L, 2L)).thenReturn(Optional.empty());
        Tracker tracker = new Tracker();
        tracker.setScope(TrackerScope.PERSONAL);
        when(trackers.findById(10L)).thenReturn(Optional.of(tracker));

        var response = service.add(10L, new AddMemberRequest("ana", TrackerRole.CONTRIBUTOR), OWNER);

        assertThat(response.userId()).isEqualTo(2L);
        assertThat(tracker.getScope()).isEqualTo(TrackerScope.SHARED);
        verify(members).save(any(TrackerMember.class));
    }

    @Test
    void theOwnerFindsOnlyMatchingActiveNonAdminPeopleWhoAreNotOnTheTrackerYet() {
        member(10L, OWNER, TrackerRole.OWNER);
        TrackerMember onIt = new TrackerMember();
        onIt.setUserId(OWNER.id());
        when(members.findAllByTrackerIdOrderByCreatedAt(10L)).thenReturn(java.util.List.of(onIt));
        when(users.list()).thenReturn(java.util.List.of(
                user(OWNER.id(), "rod", Role.CREATOR, UserStatus.ACTIVE),
                user(2L, "ana", Role.CREATOR, UserStatus.ACTIVE),
                user(3L, "boss", Role.ADMIN, UserStatus.ACTIVE),
                user(4L, "gone", Role.CREATOR, UserStatus.DISABLED)));

        assertThat(service.invitable(10L, "an", OWNER)).extracting(p -> p.username()).containsExactly("ana");
        assertThat(service.invitable(10L, "ROD", OWNER)).isEmpty();
        assertThat(service.invitable(10L, "  ", OWNER)).isEmpty();
    }

    @Test
    void aContributorCannotSeeWhoCanBeInvited() {
        member(10L, ANA, TrackerRole.CONTRIBUTOR);

        assertThatThrownBy(() -> service.invitable(10L, "an", ANA)).isInstanceOf(ApiException.class);
    }

    private static com.rpgjr.piggie.model.dto.user.UserResponse user(Long id, String name, Role role, UserStatus status) {
        return new com.rpgjr.piggie.model.dto.user.UserResponse(id, name, name, role, status, false, null, null);
    }

    @Test
    void cannotInviteAsOwner() {
        member(10L, OWNER, TrackerRole.OWNER);

        assertThatThrownBy(() -> service.add(10L, new AddMemberRequest("ana", TrackerRole.OWNER), OWNER))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("INVALID_ROLE");
    }

    @Test
    void ownerCannotBeRemoved() {
        member(10L, OWNER, TrackerRole.OWNER);

        assertThatThrownBy(() -> service.remove(10L, 1L, OWNER))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("OWNER_FIXED");
    }

    @Test
    void removingTheLastGuestMakesTheTrackerPersonalAgain() {
        member(10L, OWNER, TrackerRole.OWNER);
        member(10L, ANA, TrackerRole.VIEWER);
        when(members.countByTrackerId(10L)).thenReturn(1L);
        Tracker tracker = new Tracker();
        tracker.setScope(TrackerScope.SHARED);
        when(trackers.findById(10L)).thenReturn(Optional.of(tracker));

        service.remove(10L, 2L, OWNER);

        assertThat(tracker.getScope()).isEqualTo(TrackerScope.PERSONAL);
    }

    @Test
    void memberCanLeaveButNotRemoveOthers() {
        member(10L, ANA, TrackerRole.CONTRIBUTOR);
        when(members.countByTrackerId(10L)).thenReturn(2L);

        service.remove(10L, 2L, ANA);

        assertThatThrownBy(() -> service.remove(10L, 5L, ANA))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("OWNER_ONLY");
    }

    @Test
    void membersOfALinkedExpenseTrackerAreManagedOnTheBudget() {
        member(11L, OWNER, TrackerRole.OWNER);
        Tracker linked = new Tracker();
        linked.setParentTrackerId(10L);
        when(trackers.findById(11L)).thenReturn(Optional.of(linked));

        assertThatThrownBy(() -> service.add(11L, new AddMemberRequest("ana", TrackerRole.VIEWER), OWNER))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("MANAGED_BY_BUDGET");
    }

    @Test
    void invitingToABudgetAlsoInvitesToItsExpenseTrackers() {
        member(10L, OWNER, TrackerRole.OWNER);
        User ana = new User();
        ana.setId(2L);
        ana.setUsername("ana");
        ana.setDisplayName("Ana");
        when(users.findActiveByUsername("ana")).thenReturn(Optional.of(ana));
        when(members.findByTrackerIdAndUserId(10L, 2L)).thenReturn(Optional.empty());
        Tracker budget = new Tracker();
        when(trackers.findById(10L)).thenReturn(Optional.of(budget));
        Tracker child = new Tracker();
        child.setId(20L);
        when(trackers.findAllByParentTrackerId(10L)).thenReturn(java.util.List.of(child));

        service.add(10L, new AddMemberRequest("ana", TrackerRole.CONTRIBUTOR), OWNER);

        org.mockito.ArgumentCaptor<TrackerMember> saved = org.mockito.ArgumentCaptor.forClass(TrackerMember.class);
        verify(members, org.mockito.Mockito.times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(TrackerMember::getTrackerId).containsExactlyInAnyOrder(10L, 20L);
    }
}

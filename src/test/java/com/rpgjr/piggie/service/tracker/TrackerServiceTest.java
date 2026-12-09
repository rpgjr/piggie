package com.rpgjr.piggie.service.tracker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.rpgjr.piggie.TestSupport;
import com.rpgjr.piggie.enums.DebtDirection;
import com.rpgjr.piggie.enums.Role;
import com.rpgjr.piggie.enums.TrackerRole;
import com.rpgjr.piggie.enums.TrackerScope;
import com.rpgjr.piggie.enums.TrackerType;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.tracker.CreateTrackerRequest;
import com.rpgjr.piggie.model.entity.tracker.Tracker;
import com.rpgjr.piggie.repository.tracker.TrackerRepository;

class TrackerServiceTest {

    private static final AuthUser CREATOR = new AuthUser(1L, "rod", Role.CREATOR, false);

    private TrackerRepository trackers;
    private TrackerMemberService members;
    private TrackerService service;

    @BeforeEach
    void setUp() {
        trackers = mock(TrackerRepository.class);
        members = mock(TrackerMemberService.class);
        service = new TrackerService(trackers, members, TestSupport.clockAt("2026-12-08T00:00:00Z"));
        when(trackers.save(any(Tracker.class))).thenAnswer(i -> {
            Tracker t = i.getArgument(0);
            t.setId(10L);
            return t;
        });
        when(members.canWrite(any(), any())).thenReturn(true);
    }

    private static CreateTrackerRequest request(TrackerType type, DebtDirection direction, String counterparty,
            Integer day1, Integer day2) {
        return new CreateTrackerRequest("  Home  ", type, null, day1, day2, direction, counterparty, null);
    }

    @Test
    void createMakesThePersonOwnerAndStartsPersonal() {
        var response = service.create(request(TrackerType.SUBSCRIPTION, null, null, null, null), CREATOR);

        assertThat(response.name()).isEqualTo("Home");
        assertThat(response.scope()).isEqualTo(TrackerScope.PERSONAL);
        assertThat(response.myRole()).isEqualTo(TrackerRole.OWNER);
        verify(members).addOwner(10L, 1L);
    }

    @Test
    void budgetDefaultsToCutoffs15And30() {
        var response = service.create(request(TrackerType.BUDGET, null, null, null, null), CREATOR);

        assertThat(response.cutoffDay1()).isEqualTo(15);
        assertThat(response.cutoffDay2()).isEqualTo(30);
    }

    @Test
    void budgetRejectsCutoffsOutOfOrder() {
        assertThatThrownBy(() -> service.create(request(TrackerType.BUDGET, null, null, 20, 10), CREATOR))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("INVALID_CUTOFF");
    }

    @Test
    void debtNeedsDirectionAndCounterparty() {
        assertThatThrownBy(() -> service.create(request(TrackerType.DEBT, null, "Mia", null, null), CREATOR))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("DEBT_DETAILS_REQUIRED");

        var ok = service.create(request(TrackerType.DEBT, DebtDirection.OWED_TO_ME, "Mia", null, null), CREATOR);
        assertThat(ok.counterpartyName()).isEqualTo("Mia");
    }

    @Test
    void anExpenseTrackerCannotBeCreatedOnItsOwn() {
        assertThatThrownBy(() -> service.create(request(TrackerType.EXPENSE, null, null, null, null), CREATOR))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo("EXPENSE_NEEDS_BUDGET");
    }

    @Test
    void adminAndViewerAccountsCannotCreate() {
        for (Role role : new Role[] { Role.ADMIN, Role.VIEWER }) {
            AuthUser user = new AuthUser(9L, "x", role, false);
            assertThatThrownBy(() -> service.create(request(TrackerType.SUBSCRIPTION, null, null, null, null), user))
                    .isInstanceOf(ApiException.class)
                    .extracting(e -> ((ApiException) e).getCode()).isEqualTo("NOT_A_CREATOR");
        }
    }
}

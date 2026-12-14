package com.rpgjr.piggie.service.dashboard;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rpgjr.piggie.enums.WidgetType;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.dashboard.TileRequest;
import com.rpgjr.piggie.model.dto.dashboard.TileResponse;
import com.rpgjr.piggie.model.entity.dashboard.DashboardWidget;
import com.rpgjr.piggie.repository.dashboard.DashboardWidgetRepository;
import com.rpgjr.piggie.service.account.AccountService;
import com.rpgjr.piggie.service.tracker.TrackerMemberService;

import lombok.RequiredArgsConstructor;

/** The extra tiles a person picked for a Budget tracker. Income, savings, expenses and excess are always there and are not stored. */
@Service
@RequiredArgsConstructor
public class TileService {

    private final DashboardWidgetRepository widgetRepository;
    private final TrackerMemberService memberService;
    private final AccountService accountService;

    @Transactional(readOnly = true)
    public List<TileResponse> list(Long trackerId, AuthUser caller) {
        memberService.requireMember(trackerId, caller);
        return widgetRepository.findAllByTrackerIdAndUserIdOrderBySortOrderAscIdAsc(trackerId, caller.id()).stream().map(TileService::toResponse).toList();
    }

    @Transactional
    public List<TileResponse> add(Long trackerId, TileRequest request, AuthUser caller) {
        memberService.requireMember(trackerId, caller);
        if (request.type() == WidgetType.CARD_BALANCE) {
            if (request.accountId() == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "CARD_REQUIRED", "Pick a card.");
            }
            accountService.get(trackerId, request.accountId());
        }
        DashboardWidget tile = new DashboardWidget();
        tile.setTrackerId(trackerId);
        tile.setUserId(caller.id());
        tile.setWidgetType(request.type());
        tile.setAccountId(request.type() == WidgetType.CARD_BALANCE ? request.accountId() : null);
        tile.setLabel(blankToNull(request.label()));
        tile.setSortOrder(list(trackerId, caller).size());
        widgetRepository.save(tile);
        return list(trackerId, caller);
    }

    @Transactional
    public List<TileResponse> rename(Long trackerId, Long id, String label, AuthUser caller) {
        memberService.requireMember(trackerId, caller);
        DashboardWidget tile = require(trackerId, id, caller);
        tile.setLabel(blankToNull(label));
        widgetRepository.save(tile);
        return list(trackerId, caller);
    }

    @Transactional
    public List<TileResponse> remove(Long trackerId, Long id, AuthUser caller) {
        memberService.requireMember(trackerId, caller);
        widgetRepository.delete(require(trackerId, id, caller));
        return list(trackerId, caller);
    }

    private DashboardWidget require(Long trackerId, Long id, AuthUser caller) {
        return widgetRepository.findByIdAndTrackerIdAndUserId(id, trackerId, caller.id())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TILE_NOT_FOUND", "That tile does not exist."));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static TileResponse toResponse(DashboardWidget w) {
        return new TileResponse(w.getId(), w.getWidgetType(), w.getAccountId(), w.getLabel());
    }
}

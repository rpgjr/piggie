package com.rpgjr.piggie.controller.tracker;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.rpgjr.piggie.model.dto.tracker.AddMemberRequest;
import com.rpgjr.piggie.model.dto.tracker.CreateTrackerRequest;
import com.rpgjr.piggie.model.dto.tracker.MemberResponse;
import com.rpgjr.piggie.model.dto.tracker.TrackerResponse;
import com.rpgjr.piggie.model.dto.tracker.UpdateMemberRequest;
import com.rpgjr.piggie.model.dto.tracker.UpdateTrackerRequest;
import com.rpgjr.piggie.security.CurrentUser;
import com.rpgjr.piggie.service.tracker.TrackerMemberService;
import com.rpgjr.piggie.service.tracker.TrackerService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Trackers and their members. Access is checked per tracker in the services. */
@RestController
@RequestMapping("/api/trackers")
@RequiredArgsConstructor
public class TrackerController {

    private final TrackerService trackerService;
    private final TrackerMemberService memberService;

    @GetMapping
    public List<TrackerResponse> list(@RequestParam(defaultValue = "false") boolean archived) {
        return trackerService.list(CurrentUser.get(), archived);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TrackerResponse create(@Valid @RequestBody CreateTrackerRequest request) {
        return trackerService.create(request, CurrentUser.get());
    }

    @GetMapping("/{id}")
    public TrackerResponse get(@PathVariable Long id) {
        return trackerService.get(id, CurrentUser.get());
    }

    @PatchMapping("/{id}")
    public TrackerResponse update(@PathVariable Long id, @Valid @RequestBody UpdateTrackerRequest request) {
        return trackerService.update(id, request, CurrentUser.get());
    }

    @PostMapping("/{id}/archive")
    public TrackerResponse archive(@PathVariable Long id) {
        return trackerService.archive(id, CurrentUser.get());
    }

    @PostMapping("/{id}/restore")
    public TrackerResponse restore(@PathVariable Long id) {
        return trackerService.restore(id, CurrentUser.get());
    }

    @GetMapping("/{id}/members")
    public List<MemberResponse> members(@PathVariable Long id) {
        return memberService.list(id, CurrentUser.get());
    }

    /** Who matches the search, for picking the person a new debt tracker is shared with. */
    @GetMapping("/people")
    public List<com.rpgjr.piggie.model.dto.tracker.InvitableResponse> people(@RequestParam(defaultValue = "") String q) {
        return memberService.people(q, CurrentUser.get());
    }

    /** Who matches the search and can still be invited, for the owner's picker. */
    @GetMapping("/{id}/members/invitable")
    public List<com.rpgjr.piggie.model.dto.tracker.InvitableResponse> invitable(@PathVariable Long id, @RequestParam(defaultValue = "") String q) {
        return memberService.invitable(id, q, CurrentUser.get());
    }

    @PostMapping("/{id}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public MemberResponse addMember(@PathVariable Long id, @Valid @RequestBody AddMemberRequest request) {
        return memberService.add(id, request, CurrentUser.get());
    }

    @PatchMapping("/{id}/members/{userId}")
    public MemberResponse changeRole(@PathVariable Long id, @PathVariable Long userId,
            @Valid @RequestBody UpdateMemberRequest request) {
        return memberService.changeRole(id, userId, request, CurrentUser.get());
    }

    @DeleteMapping("/{id}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(@PathVariable Long id, @PathVariable Long userId) {
        memberService.remove(id, userId, CurrentUser.get());
    }
}

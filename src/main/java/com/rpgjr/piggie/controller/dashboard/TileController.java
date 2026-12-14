package com.rpgjr.piggie.controller.dashboard;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.rpgjr.piggie.model.dto.dashboard.LabelRequest;
import com.rpgjr.piggie.model.dto.dashboard.TileRequest;
import com.rpgjr.piggie.model.dto.dashboard.TileResponse;
import com.rpgjr.piggie.security.CurrentUser;
import com.rpgjr.piggie.service.dashboard.TileService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** The extra summary tiles of a Budget tracker, one list per person. */
@RestController
@RequestMapping("/api/trackers/{trackerId}/tiles")
@RequiredArgsConstructor
public class TileController {

    private final TileService tileService;

    @GetMapping
    public List<TileResponse> list(@PathVariable Long trackerId) {
        return tileService.list(trackerId, CurrentUser.get());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public List<TileResponse> add(@PathVariable Long trackerId, @Valid @RequestBody TileRequest request) {
        return tileService.add(trackerId, request, CurrentUser.get());
    }

    @PatchMapping("/{id}")
    public List<TileResponse> rename(@PathVariable Long trackerId, @PathVariable Long id, @Valid @RequestBody LabelRequest request) {
        return tileService.rename(trackerId, id, request.label(), CurrentUser.get());
    }

    @DeleteMapping("/{id}")
    public List<TileResponse> remove(@PathVariable Long trackerId, @PathVariable Long id) {
        return tileService.remove(trackerId, id, CurrentUser.get());
    }
}

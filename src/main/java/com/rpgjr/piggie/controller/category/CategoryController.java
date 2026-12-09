package com.rpgjr.piggie.controller.category;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.rpgjr.piggie.model.dto.category.CategoryRequest;
import com.rpgjr.piggie.model.dto.category.CategoryResponse;
import com.rpgjr.piggie.security.CurrentUser;
import com.rpgjr.piggie.service.category.CategoryService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/trackers/{trackerId}/categories")
@RequiredArgsConstructor
public class CategoryController {

    private final CategoryService categoryService;

    @GetMapping
    public List<CategoryResponse> list(@PathVariable Long trackerId) {
        return categoryService.list(trackerId, CurrentUser.get());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryResponse create(@PathVariable Long trackerId, @Valid @RequestBody CategoryRequest request) {
        return categoryService.create(trackerId, request, CurrentUser.get());
    }
}

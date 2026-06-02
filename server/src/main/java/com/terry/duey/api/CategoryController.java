package com.terry.duey.api;

import com.terry.duey.api.ApiResponses.DataResponse;
import com.terry.duey.api.ApiResponses.ListResponse;
import com.terry.duey.api.ApiResponses.PageMeta;
import com.terry.duey.api.CategoryDto.CategoryResponse;
import com.terry.duey.api.CategoryDto.CreateCategoryRequest;
import com.terry.duey.api.CategoryDto.UpdateCategoryRequest;
import com.terry.duey.auth.UserPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/categories")
public class CategoryController {
    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    public ListResponse<CategoryResponse> list(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(defaultValue = "false") boolean includeDeleted) {
        int cleanPage = PageSupport.page(page);
        int cleanSize = PageSupport.size(size);
        List<CategoryResponse> data =
                categoryService.list(user.userId(), includeDeleted, cleanPage, cleanSize);
        return ApiResponses.list(
                data,
                new PageMeta(
                        cleanPage,
                        cleanSize,
                        categoryService.count(user.userId(), includeDeleted)));
    }

    @PostMapping
    public DataResponse<CategoryResponse> create(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateCategoryRequest request) {
        return ApiResponses.data(categoryService.create(user.userId(), request, idempotencyKey));
    }

    @GetMapping("/{id}")
    public DataResponse<CategoryResponse> get(
            @AuthenticationPrincipal UserPrincipal user, @PathVariable String id) {
        return ApiResponses.data(categoryService.get(user.userId(), id, false));
    }

    @PatchMapping("/{id}")
    public DataResponse<CategoryResponse> update(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable String id,
            @Valid @RequestBody UpdateCategoryRequest request) {
        return ApiResponses.data(categoryService.update(user.userId(), id, request));
    }

    @DeleteMapping("/{id}")
    public DataResponse<CategoryResponse> delete(
            @AuthenticationPrincipal UserPrincipal user, @PathVariable String id) {
        return ApiResponses.data(categoryService.delete(user.userId(), id));
    }
}

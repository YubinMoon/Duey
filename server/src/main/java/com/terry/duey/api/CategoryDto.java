package com.terry.duey.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class CategoryDto {
    private CategoryDto() {}

    public record CategoryResponse(
            String id,
            String name,
            int sortOrder,
            String createdAt,
            String updatedAt,
            String deletedAt) {}

    public record CreateCategoryRequest(
            @NotBlank @Size(max = 120) String name, Integer sortOrder) {}

    public record UpdateCategoryRequest(@Size(max = 120) String name, Integer sortOrder) {}
}

package com.terry.duey.api;

import com.terry.duey.api.CategoryDto.CategoryResponse;
import com.terry.duey.api.CategoryDto.CreateCategoryRequest;
import com.terry.duey.api.CategoryDto.UpdateCategoryRequest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CategoryService {
    private static final String ENDPOINT = "/api/v1/categories";
    private static final String RESOURCE_TYPE = "category";

    private final CategoryRepository categoryRepository;
    private final IdempotencyRepository idempotencyRepository;
    private final SyncCursorService syncCursorService;

    public CategoryService(
            CategoryRepository categoryRepository,
            IdempotencyRepository idempotencyRepository,
            SyncCursorService syncCursorService) {
        this.categoryRepository = categoryRepository;
        this.idempotencyRepository = idempotencyRepository;
        this.syncCursorService = syncCursorService;
    }

    public List<CategoryResponse> list(String userId, boolean includeDeleted, int page, int size) {
        return categoryRepository.list(
                userId, includeDeleted, PageSupport.page(page), PageSupport.size(size));
    }

    public long count(String userId, boolean includeDeleted) {
        return categoryRepository.count(userId, includeDeleted);
    }

    public CategoryResponse get(String userId, String id, boolean includeDeleted) {
        return categoryRepository
                .find(userId, id, includeDeleted)
                .orElseThrow(() -> notFound("Category not found"));
    }

    @Transactional
    public CategoryResponse create(
            String userId, CreateCategoryRequest request, String idempotencyKey) {
        return idempotencyRepository
                .find(userId, ENDPOINT, idempotencyKey)
                .filter(record -> RESOURCE_TYPE.equals(record.resourceType()))
                .map(record -> get(userId, record.resourceId(), true))
                .orElseGet(() -> createNew(userId, request, idempotencyKey));
    }

    @Transactional
    public CategoryResponse update(String userId, String id, UpdateCategoryRequest request) {
        CategoryResponse current = get(userId, id, false);
        String name = request.name() == null ? current.name() : normalizedName(request.name());
        if (name.isBlank()) {
            throw badRequest("Category name must not be blank");
        }
        if (!name.equals(current.name()) && categoryRepository.existsByName(userId, name, id)) {
            throw conflict("Category name already exists");
        }
        int sortOrder = request.sortOrder() == null ? current.sortOrder() : request.sortOrder();
        String now = Instant.now().toString();
        categoryRepository.update(userId, id, name, sortOrder, now, syncCursorService.next(userId));
        return get(userId, id, false);
    }

    @Transactional
    public CategoryResponse delete(String userId, String id) {
        get(userId, id, false);
        String now = Instant.now().toString();
        categoryRepository.clearTodoReferences(userId, id, now, syncCursorService.next(userId));
        categoryRepository.clearRecurringTemplateReferences(
                userId, id, now, syncCursorService.next(userId));
        categoryRepository.softDelete(userId, id, now, syncCursorService.next(userId));
        return get(userId, id, true);
    }

    private CategoryResponse createNew(
            String userId, CreateCategoryRequest request, String idempotencyKey) {
        String name = normalizedName(request.name());
        if (categoryRepository.existsByName(userId, name, null)) {
            throw conflict("Category name already exists");
        }
        String id = UUID.randomUUID().toString();
        String now = Instant.now().toString();
        categoryRepository.insert(
                id,
                userId,
                name,
                request.sortOrder() == null ? 0 : request.sortOrder(),
                now,
                syncCursorService.next(userId));
        idempotencyRepository.save(userId, ENDPOINT, idempotencyKey, RESOURCE_TYPE, id);
        return get(userId, id, false);
    }

    private String normalizedName(String name) {
        return name == null ? "" : name.trim();
    }

    private ResponseStatusException notFound(String detail) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, detail);
    }

    private ResponseStatusException conflict(String detail) {
        return new ResponseStatusException(HttpStatus.CONFLICT, detail);
    }

    private ResponseStatusException badRequest(String detail) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, detail);
    }
}

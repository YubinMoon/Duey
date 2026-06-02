package com.terry.duey.api;

import com.terry.duey.api.TodoDto.CreateTodoRequest;
import com.terry.duey.api.TodoDto.TodoResponse;
import com.terry.duey.api.TodoDto.UpdateTodoRequest;
import com.terry.duey.api.TodoRepository.TodoSearch;
import com.terry.duey.api.TodoRepository.TodoWrite;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TodoService {
    private static final String ENDPOINT = "/api/v1/todos";
    private static final String RESOURCE_TYPE = "todo";
    private static final Set<String> DISPLAY_POLICIES =
            Set.of("DATE_RANGE", "ALWAYS_UNTIL_COMPLETE");
    private static final Set<String> STATUSES =
            Set.of("ACTIVE", "PAUSED", "COMPLETED", "CANCELLED", "ARCHIVED");
    private static final Set<String> PRIORITIES = Set.of("LOW", "NORMAL", "HIGH", "CRITICAL");
    private static final Set<String> COMPLETION_MODES =
            Set.of("CHECK", "COUNT", "DURATION", "PROGRESS", "AUTO");

    private final TodoRepository todoRepository;
    private final CategoryRepository categoryRepository;
    private final IdempotencyRepository idempotencyRepository;
    private final SyncCursorService syncCursorService;

    public TodoService(
            TodoRepository todoRepository,
            CategoryRepository categoryRepository,
            IdempotencyRepository idempotencyRepository,
            SyncCursorService syncCursorService) {
        this.todoRepository = todoRepository;
        this.categoryRepository = categoryRepository;
        this.idempotencyRepository = idempotencyRepository;
        this.syncCursorService = syncCursorService;
    }

    public List<TodoResponse> list(String userId, TodoSearch search, int page, int size) {
        TodoSearch normalized = normalizeSearch(search);
        return todoRepository.list(
                userId, normalized, PageSupport.page(page), PageSupport.size(size));
    }

    public long count(String userId, TodoSearch search) {
        return todoRepository.count(userId, normalizeSearch(search));
    }

    public TodoResponse get(String userId, String id, boolean includeDeleted) {
        return todoRepository
                .find(userId, id, includeDeleted)
                .orElseThrow(() -> notFound("Todo not found"));
    }

    @Transactional
    public TodoResponse create(String userId, CreateTodoRequest request, String idempotencyKey) {
        return idempotencyRepository
                .find(userId, ENDPOINT, idempotencyKey)
                .filter(record -> RESOURCE_TYPE.equals(record.resourceType()))
                .map(record -> get(userId, record.resourceId(), true))
                .orElseGet(() -> createNew(userId, request, idempotencyKey));
    }

    @Transactional
    public TodoResponse update(String userId, String id, UpdateTodoRequest request) {
        TodoResponse current = get(userId, id, false);
        String title = request.title() == null ? current.title() : request.title().trim();
        if (title.isBlank()) {
            throw badRequest("Todo title must not be blank");
        }
        String startDate = request.startDate() == null ? current.startDate() : request.startDate();
        String endDate = request.endDate() == null ? current.endDate() : request.endDate();
        validateDateRange(startDate, endDate);
        String categoryId =
                request.categoryId() == null
                        ? current.categoryId()
                        : nullableReference(request.categoryId());
        validateCategory(userId, categoryId);
        String now = Instant.now().toString();
        todoRepository.update(
                new TodoWrite(
                        id,
                        userId,
                        title,
                        request.description() == null
                                ? current.description()
                                : request.description().trim(),
                        categoryId,
                        startDate,
                        endDate,
                        request.completed() == null ? current.completed() : request.completed(),
                        request.recurringTemplateId() == null
                                ? current.recurringTemplateId()
                                : nullableReference(request.recurringTemplateId()),
                        request.recurringOccurrenceDate() == null
                                ? current.recurringOccurrenceDate()
                                : nullableReference(request.recurringOccurrenceDate()),
                        normalizeEnum(
                                request.displayPolicy(),
                                current.displayPolicy(),
                                DISPLAY_POLICIES,
                                "displayPolicy"),
                        normalizeEnum(request.status(), current.status(), STATUSES, "status"),
                        normalizeEnum(
                                request.priority(), current.priority(), PRIORITIES, "priority"),
                        request.originalText() == null
                                ? current.originalText()
                                : nullableText(request.originalText()),
                        request.recurrenceRule() == null
                                ? current.recurrenceRule()
                                : nullableText(request.recurrenceRule()),
                        request.reminderRule() == null
                                ? current.reminderRule()
                                : nullableText(request.reminderRule()),
                        normalizeEnum(
                                request.completionMode(),
                                current.completionMode(),
                                COMPLETION_MODES,
                                "completionMode"),
                        current.createdAt(),
                        now,
                        syncCursorService.next(userId),
                        current.deletedAt()));
        return get(userId, id, false);
    }

    @Transactional
    public TodoResponse delete(String userId, String id) {
        get(userId, id, false);
        String now = Instant.now().toString();
        todoRepository.softDelete(userId, id, now, syncCursorService.next(userId));
        return get(userId, id, true);
    }

    private TodoResponse createNew(
            String userId, CreateTodoRequest request, String idempotencyKey) {
        String title = request.title() == null ? "" : request.title().trim();
        if (title.isBlank()) {
            throw badRequest("Todo title must not be blank");
        }
        String startDate = request.startDate();
        String endDate =
                request.endDate() == null || request.endDate().isBlank()
                        ? startDate
                        : request.endDate();
        validateDateRange(startDate, endDate);
        String categoryId = nullableReference(request.categoryId());
        validateCategory(userId, categoryId);
        String id = UUID.randomUUID().toString();
        String now = Instant.now().toString();
        todoRepository.insert(
                new TodoWrite(
                        id,
                        userId,
                        title,
                        value(request.description()).trim(),
                        categoryId,
                        startDate,
                        endDate,
                        Boolean.TRUE.equals(request.completed()),
                        nullableReference(request.recurringTemplateId()),
                        nullableReference(request.recurringOccurrenceDate()),
                        normalizeEnum(
                                request.displayPolicy(),
                                "DATE_RANGE",
                                DISPLAY_POLICIES,
                                "displayPolicy"),
                        normalizeEnum(request.status(), "ACTIVE", STATUSES, "status"),
                        normalizeEnum(request.priority(), "NORMAL", PRIORITIES, "priority"),
                        nullableText(request.originalText()),
                        nullableText(request.recurrenceRule()),
                        nullableText(request.reminderRule()),
                        normalizeEnum(
                                request.completionMode(),
                                "CHECK",
                                COMPLETION_MODES,
                                "completionMode"),
                        now,
                        now,
                        syncCursorService.next(userId),
                        null));
        idempotencyRepository.save(userId, ENDPOINT, idempotencyKey, RESOURCE_TYPE, id);
        return get(userId, id, false);
    }

    private TodoSearch normalizeSearch(TodoSearch search) {
        String from = nullableReference(search.from());
        String to = nullableReference(search.to());
        if (from != null) {
            parseDate(from, "from");
        }
        if (to != null) {
            parseDate(to, "to");
        }
        if (from != null && to != null && parseDate(to, "to").isBefore(parseDate(from, "from"))) {
            throw badRequest("to must not be before from");
        }
        return new TodoSearch(
                from,
                to,
                nullableReference(search.categoryId()),
                search.status() == null
                        ? null
                        : normalizeEnum(search.status(), null, STATUSES, "status"),
                search.completed(),
                nullableReference(search.q()),
                search.includeDeleted());
    }

    private void validateCategory(String userId, String categoryId) {
        if (categoryId == null) {
            return;
        }
        categoryRepository
                .find(userId, categoryId, false)
                .orElseThrow(() -> badRequest("Category not found"));
    }

    private void validateDateRange(String startDate, String endDate) {
        LocalDate start = parseDate(startDate, "startDate");
        LocalDate end = parseDate(endDate, "endDate");
        if (end.isBefore(start)) {
            throw badRequest("endDate must not be before startDate");
        }
    }

    private LocalDate parseDate(String value, String fieldName) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException | NullPointerException exception) {
            throw badRequest(fieldName + " must be an ISO date");
        }
    }

    private String normalizeEnum(
            String value, String fallback, Set<String> allowedValues, String fieldName) {
        String normalized =
                value == null || value.isBlank() ? fallback : value.trim().toUpperCase();
        if (normalized == null || !allowedValues.contains(normalized)) {
            throw badRequest(fieldName + " is invalid");
        }
        return normalized;
    }

    private String nullableReference(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String nullableText(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String value(String value) {
        return value == null ? "" : value;
    }

    private ResponseStatusException notFound(String detail) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, detail);
    }

    private ResponseStatusException badRequest(String detail) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, detail);
    }
}

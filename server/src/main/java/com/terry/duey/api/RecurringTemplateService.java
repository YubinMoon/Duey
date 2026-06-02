package com.terry.duey.api;

import com.terry.duey.api.RecurringTemplateDto.CreateRecurringTemplateRequest;
import com.terry.duey.api.RecurringTemplateDto.RecurringTemplateResponse;
import com.terry.duey.api.RecurringTemplateDto.UpdateRecurringTemplateRequest;
import com.terry.duey.api.RecurringTemplateRepository.RecurringTemplateRecord;
import com.terry.duey.api.RecurringTemplateRepository.RecurringTemplateWrite;
import com.terry.duey.api.TodoRepository.TodoWrite;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RecurringTemplateService {
    private static final String ENDPOINT = "/api/v1/recurring-templates";
    private static final String RESOURCE_TYPE = "recurringTemplate";
    private static final int GENERATION_DAYS = 180;
    private static final ZoneId SERVER_ZONE = ZoneId.of("Asia/Seoul");
    private static final Set<String> REPEAT_TYPES = Set.of("DAILY", "WEEKLY", "MONTHLY");
    private static final Map<String, Integer> WEEKLY_DAY_VALUES =
            Map.of(
                    "SUNDAY", 1,
                    "MONDAY", 2,
                    "TUESDAY", 3,
                    "WEDNESDAY", 4,
                    "THURSDAY", 5,
                    "FRIDAY", 6,
                    "SATURDAY", 7);
    private static final Map<Integer, String> WEEKLY_DAY_NAMES =
            Map.of(
                    1, "SUNDAY",
                    2, "MONDAY",
                    3, "TUESDAY",
                    4, "WEDNESDAY",
                    5, "THURSDAY",
                    6, "FRIDAY",
                    7, "SATURDAY");

    private final RecurringTemplateRepository recurringTemplateRepository;
    private final TodoRepository todoRepository;
    private final CategoryRepository categoryRepository;
    private final IdempotencyRepository idempotencyRepository;
    private final SyncCursorService syncCursorService;
    private final Clock clock;

    @Autowired
    public RecurringTemplateService(
            RecurringTemplateRepository recurringTemplateRepository,
            TodoRepository todoRepository,
            CategoryRepository categoryRepository,
            IdempotencyRepository idempotencyRepository,
            SyncCursorService syncCursorService) {
        this(
                recurringTemplateRepository,
                todoRepository,
                categoryRepository,
                idempotencyRepository,
                syncCursorService,
                Clock.system(SERVER_ZONE));
    }

    RecurringTemplateService(
            RecurringTemplateRepository recurringTemplateRepository,
            TodoRepository todoRepository,
            CategoryRepository categoryRepository,
            IdempotencyRepository idempotencyRepository,
            SyncCursorService syncCursorService,
            Clock clock) {
        this.recurringTemplateRepository = recurringTemplateRepository;
        this.todoRepository = todoRepository;
        this.categoryRepository = categoryRepository;
        this.idempotencyRepository = idempotencyRepository;
        this.syncCursorService = syncCursorService;
        this.clock = clock;
    }

    public List<RecurringTemplateResponse> list(
            String userId, boolean includeDeleted, int page, int size) {
        return recurringTemplateRepository
                .list(userId, includeDeleted, PageSupport.page(page), PageSupport.size(size))
                .stream()
                .map(this::toResponse)
                .toList();
    }

    public long count(String userId, boolean includeDeleted) {
        return recurringTemplateRepository.count(userId, includeDeleted);
    }

    public RecurringTemplateResponse get(String userId, String id, boolean includeDeleted) {
        return recurringTemplateRepository
                .find(userId, id, includeDeleted)
                .map(this::toResponse)
                .orElseThrow(() -> notFound("Recurring template not found"));
    }

    @Transactional
    public RecurringTemplateResponse create(
            String userId, CreateRecurringTemplateRequest request, String idempotencyKey) {
        return idempotencyRepository
                .find(userId, ENDPOINT, idempotencyKey)
                .filter(record -> RESOURCE_TYPE.equals(record.resourceType()))
                .map(record -> get(userId, record.resourceId(), true))
                .orElseGet(() -> createNew(userId, request, idempotencyKey));
    }

    @Transactional
    public RecurringTemplateResponse update(
            String userId, String id, UpdateRecurringTemplateRequest request) {
        RecurringTemplateRecord current = currentRecord(userId, id);
        TemplateValues values =
                new TemplateValues(
                        request.title() == null ? current.title() : request.title().trim(),
                        request.description() == null
                                ? current.description()
                                : value(request.description()).trim(),
                        request.categoryId() == null
                                ? current.categoryId()
                                : nullableReference(request.categoryId()),
                        request.repeatStartDate() == null
                                ? current.repeatStartDate()
                                : request.repeatStartDate(),
                        request.repeatEndDate() == null
                                ? current.repeatEndDate()
                                : request.repeatEndDate(),
                        request.repeatType() == null ? current.repeatType() : request.repeatType(),
                        request.weeklyDays() == null
                                ? current.weeklyDays()
                                : toStorageWeeklyDays(request.weeklyDays()),
                        request.monthlyDay() == null ? current.monthlyDay() : request.monthlyDay(),
                        request.periodLengthDays() == null
                                ? current.periodLengthDays()
                                : request.periodLengthDays());
        validateValues(userId, values);
        String now = Instant.now().toString();
        recurringTemplateRepository.detachCompletedTodos(
                userId, id, now, syncCursorService.next(userId));
        recurringTemplateRepository.softDeleteIncompleteTodos(
                userId, id, now, syncCursorService.next(userId));
        recurringTemplateRepository.update(
                new RecurringTemplateWrite(
                        id,
                        userId,
                        values.title(),
                        values.description(),
                        values.categoryId(),
                        values.repeatStartDate(),
                        values.repeatEndDate(),
                        values.repeatType(),
                        values.weeklyDays(),
                        values.monthlyDay(),
                        values.periodLengthDays(),
                        null,
                        current.createdAt(),
                        now,
                        syncCursorService.next(userId),
                        current.deletedAt()));
        generateTodos(userId, currentRecord(userId, id), now);
        return get(userId, id, false);
    }

    @Transactional
    public RecurringTemplateResponse delete(String userId, String id) {
        currentRecord(userId, id);
        String now = Instant.now().toString();
        recurringTemplateRepository.detachCompletedTodos(
                userId, id, now, syncCursorService.next(userId));
        recurringTemplateRepository.softDeleteIncompleteTodos(
                userId, id, now, syncCursorService.next(userId));
        recurringTemplateRepository.softDelete(userId, id, now, syncCursorService.next(userId));
        return get(userId, id, true);
    }

    private RecurringTemplateResponse createNew(
            String userId, CreateRecurringTemplateRequest request, String idempotencyKey) {
        TemplateValues values =
                new TemplateValues(
                        value(request.title()).trim(),
                        value(request.description()).trim(),
                        nullableReference(request.categoryId()),
                        request.repeatStartDate(),
                        request.repeatEndDate(),
                        request.repeatType(),
                        toStorageWeeklyDays(request.weeklyDays()),
                        request.monthlyDay() == null ? 1 : request.monthlyDay(),
                        request.periodLengthDays() == null ? 1 : request.periodLengthDays());
        validateValues(userId, values);
        String id = UUID.randomUUID().toString();
        String now = Instant.now().toString();
        recurringTemplateRepository.insert(
                new RecurringTemplateWrite(
                        id,
                        userId,
                        values.title(),
                        values.description(),
                        values.categoryId(),
                        values.repeatStartDate(),
                        values.repeatEndDate(),
                        values.repeatType(),
                        values.weeklyDays(),
                        values.monthlyDay(),
                        values.periodLengthDays(),
                        null,
                        now,
                        now,
                        syncCursorService.next(userId),
                        null));
        generateTodos(userId, currentRecord(userId, id), now);
        idempotencyRepository.save(userId, ENDPOINT, idempotencyKey, RESOURCE_TYPE, id);
        return get(userId, id, false);
    }

    private void generateTodos(String userId, RecurringTemplateRecord template, String now) {
        List<LocalDate> occurrences = occurrences(template);
        for (LocalDate occurrence : occurrences) {
            todoRepository.insert(
                    new TodoWrite(
                            UUID.randomUUID().toString(),
                            userId,
                            template.title(),
                            template.description(),
                            template.categoryId(),
                            occurrence.toString(),
                            occurrence.plusDays(template.periodLengthDays() - 1L).toString(),
                            false,
                            template.id(),
                            occurrence.toString(),
                            "DATE_RANGE",
                            "ACTIVE",
                            "NORMAL",
                            null,
                            null,
                            null,
                            "CHECK",
                            now,
                            now,
                            syncCursorService.next(userId),
                            null));
        }
        occurrences.stream()
                .max(Comparator.naturalOrder())
                .ifPresent(
                        last ->
                                recurringTemplateRepository.updateLastGeneratedUntil(
                                        userId,
                                        template.id(),
                                        last.toString(),
                                        now,
                                        syncCursorService.next(userId)));
    }

    private List<LocalDate> occurrences(RecurringTemplateRecord template) {
        LocalDate today = LocalDate.now(clock);
        LocalDate from = max(parseDate(template.repeatStartDate(), "repeatStartDate"), today);
        LocalDate until =
                min(
                        parseDate(template.repeatEndDate(), "repeatEndDate"),
                        today.plusDays(GENERATION_DAYS));
        if (from.isAfter(until)) {
            return List.of();
        }
        return switch (template.repeatType()) {
            case "DAILY" -> dailyOccurrences(from, until);
            case "WEEKLY" -> weeklyOccurrences(template.weeklyDays(), from, until);
            case "MONTHLY" -> monthlyOccurrences(template.monthlyDay(), from, until);
            default -> List.of();
        };
    }

    private List<LocalDate> dailyOccurrences(LocalDate from, LocalDate until) {
        List<LocalDate> dates = new ArrayList<>();
        LocalDate current = from;
        while (!current.isAfter(until)) {
            dates.add(current);
            current = current.plusDays(1);
        }
        return dates;
    }

    private List<LocalDate> weeklyOccurrences(String weeklyDays, LocalDate from, LocalDate until) {
        Set<Integer> allowedDays = storageWeeklyDaysSet(weeklyDays);
        if (allowedDays.isEmpty()) {
            return List.of();
        }
        return dailyOccurrences(from, until).stream()
                .filter(date -> allowedDays.contains(androidCalendarDay(date)))
                .toList();
    }

    private List<LocalDate> monthlyOccurrences(int monthlyDay, LocalDate from, LocalDate until) {
        List<LocalDate> dates = new ArrayList<>();
        YearMonth month = YearMonth.from(from);
        YearMonth lastMonth = YearMonth.from(until);
        while (!month.isAfter(lastMonth)) {
            if (monthlyDay <= month.lengthOfMonth()) {
                LocalDate date = month.atDay(monthlyDay);
                if (!date.isBefore(from) && !date.isAfter(until)) {
                    dates.add(date);
                }
            }
            month = month.plusMonths(1);
        }
        return dates;
    }

    private void validateValues(String userId, TemplateValues values) {
        if (values.title().isBlank()) {
            throw badRequest("Recurring template title must not be blank");
        }
        validateCategory(userId, values.categoryId());
        LocalDate start = parseDate(values.repeatStartDate(), "repeatStartDate");
        LocalDate end = parseDate(values.repeatEndDate(), "repeatEndDate");
        if (end.isBefore(start)) {
            throw badRequest("repeatEndDate must not be before repeatStartDate");
        }
        if (!REPEAT_TYPES.contains(values.repeatType())) {
            throw badRequest("repeatType is invalid");
        }
        if ("WEEKLY".equals(values.repeatType())
                && storageWeeklyDaysSet(values.weeklyDays()).isEmpty()) {
            throw badRequest("weeklyDays must not be empty for weekly templates");
        }
        if (values.monthlyDay() < 1 || values.monthlyDay() > 31) {
            throw badRequest("monthlyDay must be between 1 and 31");
        }
        if (values.periodLengthDays() < 1) {
            throw badRequest("periodLengthDays must be at least 1");
        }
    }

    private void validateCategory(String userId, String categoryId) {
        if (categoryId == null) {
            return;
        }
        categoryRepository
                .find(userId, categoryId, false)
                .orElseThrow(() -> badRequest("Category not found"));
    }

    private RecurringTemplateRecord currentRecord(String userId, String id) {
        return recurringTemplateRepository
                .find(userId, id, false)
                .orElseThrow(() -> notFound("Recurring template not found"));
    }

    private RecurringTemplateResponse toResponse(RecurringTemplateRecord record) {
        return new RecurringTemplateResponse(
                record.id(),
                record.title(),
                record.description(),
                record.categoryId(),
                record.repeatStartDate(),
                record.repeatEndDate(),
                record.repeatType(),
                fromStorageWeeklyDays(record.weeklyDays()),
                record.monthlyDay(),
                record.periodLengthDays(),
                record.lastGeneratedUntil(),
                record.createdAt(),
                record.updatedAt(),
                record.deletedAt());
    }

    private String toStorageWeeklyDays(List<String> weeklyDays) {
        if (weeklyDays == null) {
            return "";
        }
        LinkedHashSet<Integer> days = new LinkedHashSet<>();
        for (String day : weeklyDays) {
            String normalized = day == null ? "" : day.trim().toUpperCase();
            Integer value = WEEKLY_DAY_VALUES.get(normalized);
            if (value == null) {
                throw badRequest("weeklyDays contains an invalid day");
            }
            days.add(value);
        }
        return days.stream()
                .sorted()
                .map(String::valueOf)
                .reduce((left, right) -> left + "," + right)
                .orElse("");
    }

    private List<String> fromStorageWeeklyDays(String weeklyDays) {
        return storageWeeklyDaysSet(weeklyDays).stream()
                .sorted()
                .map(WEEKLY_DAY_NAMES::get)
                .toList();
    }

    private Set<Integer> storageWeeklyDaysSet(String weeklyDays) {
        if (weeklyDays == null || weeklyDays.isBlank()) {
            return Set.of();
        }
        Set<Integer> days = new LinkedHashSet<>();
        for (String day : weeklyDays.split(",")) {
            try {
                int value = Integer.parseInt(day.trim());
                if (WEEKLY_DAY_NAMES.containsKey(value)) {
                    days.add(value);
                }
            } catch (NumberFormatException ignored) {
                // Ignore malformed legacy values and let validation handle empty weekly rules.
            }
        }
        return days;
    }

    private int androidCalendarDay(LocalDate date) {
        int javaDay = date.getDayOfWeek().getValue();
        return javaDay == 7 ? 1 : javaDay + 1;
    }

    private LocalDate parseDate(String value, String fieldName) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException | NullPointerException exception) {
            throw badRequest(fieldName + " must be an ISO date");
        }
    }

    private LocalDate max(LocalDate left, LocalDate right) {
        return left.isAfter(right) ? left : right;
    }

    private LocalDate min(LocalDate left, LocalDate right) {
        return left.isBefore(right) ? left : right;
    }

    private String normalizeRepeatType(String repeatType) {
        return repeatType == null ? "" : repeatType.trim().toUpperCase();
    }

    private String nullableReference(String value) {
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

    private record TemplateValues(
            String title,
            String description,
            String categoryId,
            String repeatStartDate,
            String repeatEndDate,
            String repeatType,
            String weeklyDays,
            int monthlyDay,
            int periodLengthDays) {
        TemplateValues {
            repeatType = repeatType == null ? "" : repeatType.trim().toUpperCase();
        }
    }
}

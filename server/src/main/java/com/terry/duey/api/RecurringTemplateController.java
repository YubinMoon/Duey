package com.terry.duey.api;

import com.terry.duey.api.ApiResponses.DataResponse;
import com.terry.duey.api.ApiResponses.ListResponse;
import com.terry.duey.api.ApiResponses.PageMeta;
import com.terry.duey.api.RecurringTemplateDto.CreateRecurringTemplateRequest;
import com.terry.duey.api.RecurringTemplateDto.RecurringTemplateResponse;
import com.terry.duey.api.RecurringTemplateDto.UpdateRecurringTemplateRequest;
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
@RequestMapping("/api/v1/recurring-templates")
public class RecurringTemplateController {
    private final RecurringTemplateService recurringTemplateService;

    public RecurringTemplateController(RecurringTemplateService recurringTemplateService) {
        this.recurringTemplateService = recurringTemplateService;
    }

    @GetMapping
    public ListResponse<RecurringTemplateResponse> list(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(defaultValue = "false") boolean includeDeleted) {
        int cleanPage = PageSupport.page(page);
        int cleanSize = PageSupport.size(size);
        List<RecurringTemplateResponse> data =
                recurringTemplateService.list(user.userId(), includeDeleted, cleanPage, cleanSize);
        return ApiResponses.list(
                data,
                new PageMeta(
                        cleanPage,
                        cleanSize,
                        recurringTemplateService.count(user.userId(), includeDeleted)));
    }

    @PostMapping
    public DataResponse<RecurringTemplateResponse> create(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateRecurringTemplateRequest request) {
        return ApiResponses.data(
                recurringTemplateService.create(user.userId(), request, idempotencyKey));
    }

    @GetMapping("/{id}")
    public DataResponse<RecurringTemplateResponse> get(
            @AuthenticationPrincipal UserPrincipal user, @PathVariable String id) {
        return ApiResponses.data(recurringTemplateService.get(user.userId(), id, false));
    }

    @PatchMapping("/{id}")
    public DataResponse<RecurringTemplateResponse> update(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable String id,
            @Valid @RequestBody UpdateRecurringTemplateRequest request) {
        return ApiResponses.data(recurringTemplateService.update(user.userId(), id, request));
    }

    @DeleteMapping("/{id}")
    public DataResponse<RecurringTemplateResponse> delete(
            @AuthenticationPrincipal UserPrincipal user, @PathVariable String id) {
        return ApiResponses.data(recurringTemplateService.delete(user.userId(), id));
    }
}

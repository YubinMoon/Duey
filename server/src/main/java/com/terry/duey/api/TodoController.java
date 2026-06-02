package com.terry.duey.api;

import com.terry.duey.api.ApiResponses.DataResponse;
import com.terry.duey.api.ApiResponses.ListResponse;
import com.terry.duey.api.ApiResponses.PageMeta;
import com.terry.duey.api.TodoDto.CreateTodoRequest;
import com.terry.duey.api.TodoDto.TodoResponse;
import com.terry.duey.api.TodoDto.UpdateTodoRequest;
import com.terry.duey.api.TodoRepository.TodoSearch;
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
@RequestMapping("/api/v1/todos")
public class TodoController {
    private final TodoService todoService;

    public TodoController(TodoService todoService) {
        this.todoService = todoService;
    }

    @GetMapping
    public ListResponse<TodoResponse> list(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Boolean completed,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(defaultValue = "false") boolean includeDeleted) {
        int cleanPage = PageSupport.page(page);
        int cleanSize = PageSupport.size(size);
        TodoSearch search =
                new TodoSearch(from, to, categoryId, status, completed, q, includeDeleted);
        List<TodoResponse> data = todoService.list(user.userId(), search, cleanPage, cleanSize);
        return ApiResponses.list(
                data, new PageMeta(cleanPage, cleanSize, todoService.count(user.userId(), search)));
    }

    @PostMapping
    public DataResponse<TodoResponse> create(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateTodoRequest request) {
        return ApiResponses.data(todoService.create(user.userId(), request, idempotencyKey));
    }

    @GetMapping("/{id}")
    public DataResponse<TodoResponse> get(
            @AuthenticationPrincipal UserPrincipal user, @PathVariable String id) {
        return ApiResponses.data(todoService.get(user.userId(), id, false));
    }

    @PatchMapping("/{id}")
    public DataResponse<TodoResponse> update(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable String id,
            @Valid @RequestBody UpdateTodoRequest request) {
        return ApiResponses.data(todoService.update(user.userId(), id, request));
    }

    @DeleteMapping("/{id}")
    public DataResponse<TodoResponse> delete(
            @AuthenticationPrincipal UserPrincipal user, @PathVariable String id) {
        return ApiResponses.data(todoService.delete(user.userId(), id));
    }
}

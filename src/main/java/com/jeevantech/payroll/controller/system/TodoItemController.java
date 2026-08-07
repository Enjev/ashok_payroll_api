package com.jeevantech.payroll.controller.system;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.system.TodoItemRequestDTO;
import com.jeevantech.payroll.dto.system.TodoItemResponseDTO;
import com.jeevantech.payroll.security.UserPrincipal;
import com.jeevantech.payroll.service.system.TodoItemService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/system/todos")
@RequiredArgsConstructor
public class TodoItemController {

    private final TodoItemService todoItemService;

    @PostMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<TodoItemResponseDTO>> createTodo(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @RequestBody TodoItemRequestDTO request) {
        TodoItemResponseDTO response = todoItemService.createTodoItem(currentUser.getUserId(), request);
        return ResponseEntity.ok(ApiResponse.success("Todo created successfully", response));
    }

    @PutMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<TodoItemResponseDTO>> updateTodo(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable Integer id,
            @RequestBody TodoItemRequestDTO request) {
        TodoItemResponseDTO response = todoItemService.updateTodoItem(currentUser.getUserId(), id, request);
        return ResponseEntity.ok(ApiResponse.success("Todo updated successfully", response));
    }

    @PutMapping("/{id}/toggle")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<TodoItemResponseDTO>> toggleTodoStatus(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable Integer id) {
        TodoItemResponseDTO response = todoItemService.toggleTodoItemStatus(currentUser.getUserId(), id);
        return ResponseEntity.ok(ApiResponse.success("Todo status updated successfully", response));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<Void>> deleteTodo(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @PathVariable Integer id) {
        todoItemService.deleteTodoItem(currentUser.getUserId(), id);
        return ResponseEntity.ok(ApiResponse.success("Todo deleted successfully", null));
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<List<TodoItemResponseDTO>>> getTodosByDate(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        LocalDate targetDate = date != null ? date : LocalDate.now();
        List<TodoItemResponseDTO> response = todoItemService.getTodoItemsByDate(currentUser.getUserId(), targetDate);
        return ResponseEntity.ok(ApiResponse.success("Todos fetched successfully", response));
    }
}

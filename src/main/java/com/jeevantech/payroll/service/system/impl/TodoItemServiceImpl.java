package com.jeevantech.payroll.service.system.impl;

import com.jeevantech.payroll.dto.system.TodoItemRequestDTO;
import com.jeevantech.payroll.dto.system.TodoItemResponseDTO;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.system.TodoItem;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.repository.system.TodoItemRepository;
import com.jeevantech.payroll.service.system.TodoItemService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TodoItemServiceImpl implements TodoItemService {

    private final TodoItemRepository todoItemRepository;
    private final AuthUserRepository authUserRepository;

    @Override
    @Transactional
    public TodoItemResponseDTO createTodoItem(Integer userId, TodoItemRequestDTO request) {
        AuthUser user = authUserRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        TodoItem todoItem = TodoItem.builder()
                .user(user)
                .title(request.getTitle())
                .description(request.getDescription())
                .todoDate(request.getTodoDate() != null ? request.getTodoDate() : LocalDate.now())
                .isCompleted(false)
                .build();

        return mapToDTO(todoItemRepository.save(todoItem));
    }

    @Override
    @Transactional
    public TodoItemResponseDTO updateTodoItem(Integer userId, Integer id, TodoItemRequestDTO request) {
        TodoItem todoItem = todoItemRepository.findByIdAndUser_UserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Todo item not found"));

        todoItem.setTitle(request.getTitle());
        todoItem.setDescription(request.getDescription());
        if (request.getTodoDate() != null) {
            todoItem.setTodoDate(request.getTodoDate());
        }

        return mapToDTO(todoItemRepository.save(todoItem));
    }

    @Override
    @Transactional
    public TodoItemResponseDTO toggleTodoItemStatus(Integer userId, Integer id) {
        TodoItem todoItem = todoItemRepository.findByIdAndUser_UserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Todo item not found"));

        todoItem.setIsCompleted(!todoItem.getIsCompleted());
        return mapToDTO(todoItemRepository.save(todoItem));
    }

    @Override
    @Transactional
    public void deleteTodoItem(Integer userId, Integer id) {
        TodoItem todoItem = todoItemRepository.findByIdAndUser_UserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Todo item not found"));
        todoItemRepository.delete(todoItem);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TodoItemResponseDTO> getTodoItemsByDate(Integer userId, LocalDate date) {
        return todoItemRepository.findByUser_UserIdAndTodoDateOrderByCreatedDateTimeAsc(userId, date)
                .stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }

    private TodoItemResponseDTO mapToDTO(TodoItem entity) {
        return TodoItemResponseDTO.builder()
                .id(entity.getId())
                .title(entity.getTitle())
                .description(entity.getDescription())
                .isCompleted(entity.getIsCompleted())
                .todoDate(entity.getTodoDate())
                .build();
    }
}

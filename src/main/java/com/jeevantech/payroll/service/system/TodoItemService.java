package com.jeevantech.payroll.service.system;

import com.jeevantech.payroll.dto.system.TodoItemRequestDTO;
import com.jeevantech.payroll.dto.system.TodoItemResponseDTO;

import java.time.LocalDate;
import java.util.List;

public interface TodoItemService {
    TodoItemResponseDTO createTodoItem(Integer userId, TodoItemRequestDTO request);
    
    TodoItemResponseDTO updateTodoItem(Integer userId, Integer id, TodoItemRequestDTO request);
    
    TodoItemResponseDTO toggleTodoItemStatus(Integer userId, Integer id);
    
    void deleteTodoItem(Integer userId, Integer id);
    
    List<TodoItemResponseDTO> getTodoItemsByDate(Integer userId, LocalDate date);
}

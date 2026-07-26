package com.jeevantech.payroll.repository.system;

import com.jeevantech.payroll.entity.system.TodoItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface TodoItemRepository extends JpaRepository<TodoItem, Integer> {
    
    List<TodoItem> findByUser_UserIdAndTodoDateOrderByCreatedDateTimeAsc(Integer userId, LocalDate todoDate);

    Optional<TodoItem> findByIdAndUser_UserId(Integer id, Integer userId);
}

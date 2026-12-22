package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.master.TaskRequest;
import com.jeevantech.payroll.dto.response.master.TaskResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface MasterTaskService {
    TaskResponse createTask(TaskRequest request);
    TaskResponse updateTask(Integer id, TaskRequest request);
    TaskResponse getTaskById(Integer id);
    void deleteTask(Integer id);
    Page<TaskResponse> searchTasks(String search, Long divisionId, Long departmentId, Pageable pageable);
    List<TaskResponse> getActiveTasks();
}

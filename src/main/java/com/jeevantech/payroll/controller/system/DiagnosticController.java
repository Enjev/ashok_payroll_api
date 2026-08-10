package com.jeevantech.payroll.controller.system;

import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.tams.EmpPermissionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;

@RestController
@RequestMapping("/api/diagnostic")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
public class DiagnosticController {

    private final EmpPermissionRepository permissionRepository;
    private final AuthUserRepository authUserRepository;
    private final EmpMasterRepository empMasterRepository;

    @GetMapping("/debug")
    public ResponseEntity<Map<String, Object>> debug() {
        Map<String, Object> data = new HashMap<>();

        data.put("permissions", permissionRepository.findAll());
        data.put("auth_users", authUserRepository.findAll());
        data.put("employees", empMasterRepository.findAll());

        return ResponseEntity.ok(data);
    }
}

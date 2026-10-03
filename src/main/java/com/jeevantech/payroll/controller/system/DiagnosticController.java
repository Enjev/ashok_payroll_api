package com.jeevantech.payroll.controller.system;

import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.tams.EmpPermissionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * DEV-ONLY diagnostic endpoint. Not loaded in production (spring.profiles.active != dev).
 * Even in dev this requires the highest admin permission.
 */
@Profile("dev")
@RestController
@RequestMapping("/api/diagnostic")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
public class DiagnosticController {

    private final EmpPermissionRepository permissionRepository;
    private final AuthUserRepository authUserRepository;
    private final EmpMasterRepository empMasterRepository;

    @GetMapping("/debug")
    public ResponseEntity<Map<String, Object>> debug() {
        Map<String, Object> data = new HashMap<>();

        data.put("permissions", permissionRepository.findAll());

        // Strip password hash before returning user records
        List<Map<String, Object>> safeUsers = authUserRepository.findAll().stream()
                .map(u -> {
                    Map<String, Object> safe = new HashMap<>();
                    safe.put("id", u.getUserId());
                    safe.put("username", u.getUsername());
                    safe.put("active", u.getIsActive());
                    return safe;
                })
                .collect(Collectors.toList());
        data.put("auth_users", safeUsers);

        data.put("employees", empMasterRepository.findAll());

        return ResponseEntity.ok(data);
    }
}

package com.jeevantech.payroll.controller.auth;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.entity.auth.AdminUser;
import com.jeevantech.payroll.repository.auth.AdminUserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;

@RestController
@RequestMapping("/api/v1/admin-users")
@PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
public class AdminUserController {

    @Autowired
    private AdminUserRepository adminUserRepository;

    @GetMapping("/search")
    public ResponseEntity<?> searchAdminUsers(
            @RequestParam(defaultValue = "") String searchTerm,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        
        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), Sort.by("id").descending());
        Page<AdminUser> adminUsersPage = adminUserRepository.searchAdminUsers(searchTerm, pageable);
        
        Map<String, Object> response = new HashMap<>();
        response.put("status", "success");
        
        Map<String, Object> data = new HashMap<>();
        data.put("content", adminUsersPage.getContent());
        data.put("currentPage", adminUsersPage.getNumber());
        data.put("totalElements", adminUsersPage.getTotalElements());
        data.put("totalPages", adminUsersPage.getTotalPages());
        data.put("pageSize", adminUsersPage.getSize());
        
        response.put("data", data);
        
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<AdminUser> getAdminUserById(@PathVariable Long id) {
        return adminUserRepository.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<?> createAdminUser(@RequestBody AdminUser adminUser) {
        AdminUser savedUser = adminUserRepository.save(adminUser);
        
        Map<String, Object> response = new HashMap<>();
        response.put("status", "success");
        response.put("message", "Admin user created successfully");
        response.put("data", savedUser);
        
        return ResponseEntity.ok(response);
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> updateAdminUser(@PathVariable Long id, @RequestBody AdminUser adminUserData) {
        return adminUserRepository.findById(id).map(existingUser -> {
            existingUser.setUsername(adminUserData.getUsername());
            existingUser.setEmail(adminUserData.getEmail());
            existingUser.setFirstName(adminUserData.getFirstName());
            existingUser.setLastName(adminUserData.getLastName());
            existingUser.setPhone(adminUserData.getPhone());
            existingUser.setRoleId(adminUserData.getRoleId());
            existingUser.setIsActive(adminUserData.getIsActive());
            
            AdminUser updatedUser = adminUserRepository.save(existingUser);
            
            Map<String, Object> response = new HashMap<>();
            response.put("status", "success");
            response.put("message", "Admin user updated successfully");
            response.put("data", updatedUser);
            
            return ResponseEntity.ok(response);
        }).orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteAdminUser(@PathVariable Long id) {
        return adminUserRepository.findById(id).map(user -> {
            adminUserRepository.delete(user);
            
            Map<String, Object> response = new HashMap<>();
            response.put("status", "success");
            response.put("message", "Admin user deleted successfully");
            
            return ResponseEntity.ok(response);
        }).orElse(ResponseEntity.notFound().build());
    }
}

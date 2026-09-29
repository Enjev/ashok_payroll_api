package com.jeevantech.payroll.controller.auth;

import com.jeevantech.payroll.dto.request.auth.RoleSyncBundle;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.auth.RoleSyncPreviewResponse;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.service.auth.RolePermissionSyncService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Role sync controller - what the endpoints hand to the service")
class RolePermissionSyncControllerTest {

    private RolePermissionSyncService service;
    private RolePermissionSyncController controller;
    private final Authentication admin = new UsernamePasswordAuthenticationToken("e@jeevantech.in", "n/a",
            List.of(new SimpleGrantedAuthority("ROLE_Admin"), new SimpleGrantedAuthority("ROLE_HRM"),
                    new SimpleGrantedAuthority("WEBSITE_SETTINGS:CREATE")));

    @BeforeEach
    void setUp() {
        service = mock(RolePermissionSyncService.class);
        controller = new RolePermissionSyncController(service);
    }

    @Test
    @DisplayName("export downloads a dated JSON attachment named after the environment")
    void exportIsAnAttachment() {
        RoleSyncBundle bundle = new RoleSyncBundle("payroll-role-permissions", 1, null, null,
                new RoleSyncBundle.Source("staging", "2.123"), "x", List.of());
        when(service.export(any(), anyString())).thenReturn(bundle);
        when(service.toJson(bundle)).thenReturn("{}".getBytes());

        ResponseEntity<byte[]> response = controller.export(null, admin);

        String today = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        assertThat(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
                .isEqualTo("attachment; filename=\"role-permissions-staging-" + today + ".json\"");
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
        assertThat(response.getBody()).isEqualTo("{}".getBytes());
    }

    @Test
    @DisplayName("export passes the requested role codes through, trimmed")
    void exportPassesRoleFilter() {
        RoleSyncBundle bundle = new RoleSyncBundle("payroll-role-permissions", 1, null, null, null, "x", List.of());
        when(service.export(any(), anyString())).thenReturn(bundle);
        when(service.toJson(bundle)).thenReturn(new byte[0]);

        controller.export("Admin, Staff ,", admin);

        ArgumentCaptor<java.util.Collection<String>> codes = ArgumentCaptor.forClass(java.util.Collection.class);
        verify(service).export(codes.capture(), eq("e@jeevantech.in"));
        assertThat(codes.getValue()).containsExactly("Admin", "Staff");
    }

    @Test
    @DisplayName("preview hands the service the caller's name, mode and role codes taken from ROLE_ authorities")
    void previewPassesCallerContext() throws Exception {
        RoleSyncBundle bundle = new RoleSyncBundle("payroll-role-permissions", 1, null, null, null, "x", List.of());
        RoleSyncPreviewResponse preview = new RoleSyncPreviewResponse("tok", "REPLACE", false, List.of(),
                List.of(), null, null, null, null, List.of());
        when(service.parse(any())).thenReturn(bundle);
        when(service.preview(any(), any(), anyString(), any())).thenReturn(preview);

        ResponseEntity<ApiResponse<RoleSyncPreviewResponse>> response = controller.preview(
                new MockMultipartFile("file", "roles.json", "application/json", "{}".getBytes()), "replace", admin);

        assertThat(response.getBody().getData().token()).isEqualTo("tok");
        verify(service).preview(eq(bundle), eq(RolePermissionSyncService.Mode.REPLACE), eq("e@jeevantech.in"),
                eq(Set.of("Admin", "HRM")));
    }

    @Test
    @DisplayName("an unknown mode is a 400, not a silent default")
    void unknownModeIsRefused() {
        assertThatThrownBy(() -> controller.preview(
                new MockMultipartFile("file", "roles.json", "application/json", "{}".getBytes()), "DELETE_ALL",
                admin))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("MERGE or REPLACE");
    }

    @Test
    @DisplayName("apply confirms the token for the calling user")
    void applyUsesTheCaller() {
        controller.apply("tok", admin);
        verify(service).apply("tok", "e@jeevantech.in");
    }
}

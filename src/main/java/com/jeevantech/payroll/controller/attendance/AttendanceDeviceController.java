package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.dto.response.tams.DeviceConnectivityResponse;
import com.jeevantech.payroll.dto.request.tams.DeviceRegistrationRequest;
import com.jeevantech.payroll.dto.request.tams.MachineAddressRequest;
import com.jeevantech.payroll.dto.request.tams.MachineApproveRequest;
import com.jeevantech.payroll.dto.request.tams.MachineCommandRequest;
import com.jeevantech.payroll.dto.request.tams.MachinePreRegisterRequest;
import com.jeevantech.payroll.dto.request.tams.MachineProcessingRequest;
import com.jeevantech.payroll.dto.request.tams.MachineReasonRequest;
import com.jeevantech.payroll.dto.response.tams.DeviceCommandResponse;
import com.jeevantech.payroll.dto.response.tams.DeviceEventResponse;
import com.jeevantech.payroll.dto.response.tams.DeviceHealthPoint;
import com.jeevantech.payroll.dto.response.tams.InboxPunchResponse;
import com.jeevantech.payroll.dto.response.tams.MachineDetailResponse;
import com.jeevantech.payroll.dto.response.tams.MachineSummaryResponse;
import com.jeevantech.payroll.service.attendance.push.AttendanceMachineService;
import com.jeevantech.payroll.service.attendance.push.MachineUserService;
import com.jeevantech.payroll.dto.request.tams.FingerprintCopyRequest;
import com.jeevantech.payroll.dto.request.tams.PeopleCopyRequest;
import com.jeevantech.payroll.dto.request.tams.MachinePeopleRequest;
import com.jeevantech.payroll.dto.response.tams.FingerprintCopyResponse;
import com.jeevantech.payroll.dto.response.tams.PeopleCopyResponse;
import com.jeevantech.payroll.dto.response.tams.PersonCopyRow;
import com.jeevantech.payroll.dto.response.tams.MachineUsersResponse;
import java.util.List;
import com.jeevantech.payroll.dto.request.tams.DeviceUpdateRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.tams.DeviceResponse;
import com.jeevantech.payroll.service.attendance.AttendanceDeviceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/attendance-devices")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Attendance Device Management", description = "CRUD APIs for managing attendance kiosk devices")
public class AttendanceDeviceController {

    private final AttendanceDeviceService deviceService;
    private final AttendanceMachineService machineService;
    private final MachineUserService machineUserService;

    @PostMapping
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:CREATE')")
    @Operation(summary = "Register device", description = "Register a new attendance kiosk device")
    public ResponseEntity<ApiResponse<DeviceResponse>> registerDevice(
            @Valid @RequestBody DeviceRegistrationRequest request) {
        DeviceResponse response = deviceService.registerDevice(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Device registered successfully", response));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:VIEW')")
    @Operation(summary = "List devices", description = "List all registered attendance devices")
    public ResponseEntity<ApiResponse<Page<DeviceResponse>>> listDevices(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String kind,
            Pageable pageable) {
        Page<DeviceResponse> devices = machineService.list(search, status, kind, pageable);
        return ResponseEntity.ok(ApiResponse.success("Devices retrieved successfully", devices));
    }

    @GetMapping("/{deviceId}")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:VIEW')")
    @Operation(summary = "Get device", description = "Get details of a specific attendance device")
    public ResponseEntity<ApiResponse<DeviceResponse>> getDevice(
            @PathVariable Long deviceId) {
        DeviceResponse response = deviceService.getDevice(deviceId);
        return ResponseEntity.ok(ApiResponse.success("Device retrieved successfully", response));
    }

    @PutMapping("/{deviceId}")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:UPDATE')")
    @Operation(summary = "Update device", description = "Update an existing attendance device")
    public ResponseEntity<ApiResponse<DeviceResponse>> updateDevice(
            @PathVariable Long deviceId,
            @Valid @RequestBody DeviceUpdateRequest request) {
        DeviceResponse response = deviceService.updateDevice(deviceId, request);
        return ResponseEntity.ok(ApiResponse.success("Device updated successfully", response));
    }

    @DeleteMapping("/{deviceId}")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:DELETE')")
    @Operation(summary = "Archive device", description = "Archive an attendance device. Nothing is deleted: the device leaves service and keeps its history.")
    public ResponseEntity<ApiResponse<Void>> deactivateDevice(
            @PathVariable Long deviceId) {
        deviceService.deactivateDevice(deviceId);
        return ResponseEntity.ok(ApiResponse.success("Device archived successfully", null));
    }

    @PostMapping("/{deviceId}/reset-password")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:UPDATE')")
    @Operation(summary = "Reset device password", description = "Reset an attendance device password")
    public ResponseEntity<ApiResponse<Void>> resetDevicePassword(
            @PathVariable Long deviceId,
            @Valid @RequestBody com.jeevantech.payroll.dto.request.tams.DevicePasswordResetRequest request) {
        deviceService.resetDevicePassword(deviceId, request.getPassword());
        return ResponseEntity.ok(ApiResponse.success("Device password reset successfully", null));
    }

    // ==================== Biometric machines (they call us) ====================

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:VIEW')")
    @Operation(summary = "Machine counts", description = "Waiting for approval, online, offline, and punches needing review")
    public ResponseEntity<ApiResponse<MachineSummaryResponse>> summary() {
        return ResponseEntity.ok(ApiResponse.success("Summary retrieved", machineService.summary()));
    }

    @GetMapping("/{deviceId}/detail")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:VIEW')")
    @Operation(summary = "Machine detail", description = "A machine with today's punch counts")
    public ResponseEntity<ApiResponse<MachineDetailResponse>> detail(@PathVariable Long deviceId) {
        return ResponseEntity.ok(ApiResponse.success("Machine retrieved", machineService.detail(deviceId)));
    }

    @PostMapping("/machines")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:CREATE')")
    @Operation(summary = "Add a machine by serial number", description = "Pre-register a machine before it is plugged in. It is approved from the start.")
    public ResponseEntity<ApiResponse<DeviceResponse>> preRegister(@Valid @RequestBody MachinePreRegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Machine added", machineService.preRegister(request)));
    }

    @PostMapping("/{deviceId}/approve")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:APPROVE')")
    @Operation(summary = "Approve a machine", description = "Approve a machine that has called our server")
    public ResponseEntity<ApiResponse<DeviceResponse>> approve(@PathVariable Long deviceId,
                                                               @Valid @RequestBody MachineApproveRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Machine approved", machineService.approve(deviceId, request)));
    }

    @PostMapping("/{deviceId}/reject")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:APPROVE')")
    @Operation(summary = "Reject a machine")
    public ResponseEntity<ApiResponse<DeviceResponse>> reject(@PathVariable Long deviceId,
                                                              @Valid @RequestBody(required = false) MachineReasonRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Machine rejected",
                machineService.reject(deviceId, request != null ? request.getReason() : null)));
    }

    @PostMapping("/{deviceId}/suspend")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:APPROVE')")
    @Operation(summary = "Suspend a machine", description = "Its punches are held and processed when it is resumed")
    public ResponseEntity<ApiResponse<DeviceResponse>> suspend(@PathVariable Long deviceId,
                                                               @Valid @RequestBody(required = false) MachineReasonRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Machine suspended",
                machineService.suspend(deviceId, request != null ? request.getReason() : null)));
    }

    @PostMapping("/{deviceId}/resume")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:APPROVE')")
    @Operation(summary = "Resume a suspended machine")
    public ResponseEntity<ApiResponse<DeviceResponse>> resume(@PathVariable Long deviceId) {
        return ResponseEntity.ok(ApiResponse.success("Machine resumed", machineService.resume(deviceId)));
    }

    @PostMapping("/{deviceId}/archive")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:APPROVE')")
    @Operation(summary = "Archive a machine", description = "It keeps its history and cannot be deleted")
    public ResponseEntity<ApiResponse<DeviceResponse>> archive(@PathVariable Long deviceId,
                                                               @Valid @RequestBody(required = false) MachineReasonRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Machine archived",
                machineService.archive(deviceId, request != null ? request.getReason() : null)));
    }

    @PostMapping("/{deviceId}/restore")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:APPROVE')")
    @Operation(summary = "Restore an archived machine", description = "It comes back suspended, to be checked and resumed")
    public ResponseEntity<ApiResponse<DeviceResponse>> restore(@PathVariable Long deviceId) {
        return ResponseEntity.ok(ApiResponse.success("Machine restored", machineService.restore(deviceId)));
    }

    @PostMapping("/{deviceId}/accept-ip")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:APPROVE')")
    @Operation(summary = "Accept the machine's new address", description = "Clears the address-changed alert")
    public ResponseEntity<ApiResponse<DeviceResponse>> acceptIp(
            @PathVariable Long deviceId, @RequestBody(required = false) MachineAddressRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Address accepted",
                machineService.acceptCurrentIp(deviceId, request == null ? null : request.getIp())));
    }

    @PostMapping("/{deviceId}/processing")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:APPROVE')")
    @Operation(summary = "Switch punch processing on or off", description = "While off, the machine's punches are stored but do not become attendance")
    public ResponseEntity<ApiResponse<DeviceResponse>> processing(@PathVariable Long deviceId,
                                                                  @Valid @RequestBody MachineProcessingRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Punch processing updated",
                machineService.setProcessing(deviceId, request.getEnabled(), request.getCountFrom())));
    }

    @PostMapping("/{deviceId}/commands")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:UPDATE')")
    @Operation(summary = "Send a command to a machine", description = "SYNC_LOGS, REBOOT, INFO or CHECK; the machine collects it on its next call")
    public ResponseEntity<ApiResponse<DeviceCommandResponse>> queueCommand(@PathVariable Long deviceId,
                                                                           @Valid @RequestBody MachineCommandRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Command queued", machineService.queueCommand(deviceId, request)));
    }

    @GetMapping("/{deviceId}/commands")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:VIEW')")
    @Operation(summary = "Commands sent to a machine")
    public ResponseEntity<ApiResponse<List<DeviceCommandResponse>>> commands(
            @PathVariable Long deviceId, @RequestParam(defaultValue = "50") int limit) {
        return ResponseEntity.ok(ApiResponse.success("Commands retrieved", machineService.commands(deviceId, limit)));
    }

    // ── people on a machine ─────────────────────────────────────────────────────────────────

    @GetMapping("/{deviceId}/people")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:VIEW')")
    @Operation(summary = "People on a machine", description = "As last read from the machine, matched against payroll, plus active employees not on it")
    public ResponseEntity<ApiResponse<MachineUsersResponse>> people(@PathVariable Long deviceId) {
        return ResponseEntity.ok(ApiResponse.success("People retrieved", machineUserService.machineUsers(deviceId)));
    }

    @PostMapping("/{deviceId}/people/read")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:UPDATE')")
    @Operation(summary = "Ask the machine for its list of people")
    public ResponseEntity<ApiResponse<DeviceCommandResponse>> readPeople(@PathVariable Long deviceId) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Asked the machine for its list", machineUserService.refreshUsers(deviceId)));
    }

    @PostMapping("/{deviceId}/people/add")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:UPDATE')")
    @Operation(summary = "Add employees to the machine", description = "Puts each employee's number and payroll name on the machine")
    public ResponseEntity<ApiResponse<Integer>> addPeople(@PathVariable Long deviceId,
                                                          @Valid @RequestBody MachinePeopleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Queued",
                machineUserService.addEmployees(deviceId, request.getEmpNos())));
    }

    @PostMapping("/{deviceId}/people/remove")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:UPDATE')")
    @Operation(summary = "Remove people from the machine", description = "Administrators on the machine are refused")
    public ResponseEntity<ApiResponse<Integer>> removePeople(@PathVariable Long deviceId,
                                                             @Valid @RequestBody MachinePeopleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Queued",
                machineUserService.removeUsers(deviceId, request.getEmpNos())));
    }

    @PostMapping("/{deviceId}/people/read-faces")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:UPDATE')")
    @Operation(summary = "Read people's faces from the machine", description = "Needed before they can be copied to other machines")
    public ResponseEntity<ApiResponse<Integer>> readFaces(@PathVariable Long deviceId,
                                                         @Valid @RequestBody MachinePeopleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Queued",
                machineUserService.readFaces(deviceId, request.getEmpNos())));
    }

    @PostMapping("/{deviceId}/people/read-fingerprints")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:UPDATE')")
    @Operation(summary = "Read people's fingerprints from the machine", description = "Needed before they can be copied to other machines")
    public ResponseEntity<ApiResponse<Integer>> readFingerprints(@PathVariable Long deviceId,
                                                                 @Valid @RequestBody MachinePeopleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Queued",
                machineUserService.readFingerprints(deviceId, request.getEmpNos())));
    }

    @PostMapping("/machine-people/copy-people")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:UPDATE')")
    @Operation(summary = "Copy people, with name, card, password, admin level and every fingerprint, from one machine to others")
    public ResponseEntity<ApiResponse<PeopleCopyResponse>> copyPeople(@Valid @RequestBody PeopleCopyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Queued",
                machineUserService.copyPeople(request)));
    }

    @GetMapping("/{deviceId}/copies")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:VIEW')")
    @Operation(summary = "The latest people copied to or from a machine, and how far each copy has got")
    public ResponseEntity<ApiResponse<List<PersonCopyRow>>> copies(@PathVariable Long deviceId) {
        return ResponseEntity.ok(ApiResponse.success("Copies", machineUserService.copies(deviceId)));
    }

    @PostMapping("/machine-people/copy-fingerprints")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:UPDATE')")
    @Operation(summary = "Copy fingerprints from one machine to others")
    public ResponseEntity<ApiResponse<FingerprintCopyResponse>> copyFingerprints(
            @Valid @RequestBody FingerprintCopyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Queued",
                machineUserService.copyFingerprints(request)));
    }

    @GetMapping("/{deviceId}/events")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:VIEW')")
    @Operation(summary = "A machine's event history")
    public ResponseEntity<ApiResponse<Page<DeviceEventResponse>>> events(@PathVariable Long deviceId, Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success("Events retrieved", machineService.events(deviceId, pageable)));
    }

    @GetMapping("/{deviceId}/connectivity")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:VIEW')")
    @Operation(summary = "When a machine went offline and came back")
    public ResponseEntity<ApiResponse<DeviceConnectivityResponse>> connectivity(
            @PathVariable Long deviceId, @RequestParam(defaultValue = "30") int days) {
        return ResponseEntity.ok(ApiResponse.success("Connectivity retrieved", machineService.connectivity(deviceId, days)));
    }

    @GetMapping("/{deviceId}/punches")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:VIEW')")
    @Operation(summary = "Punches a machine has sent", description = "Optionally filtered by processing status")
    public ResponseEntity<ApiResponse<Page<InboxPunchResponse>>> punches(
            @PathVariable Long deviceId, @RequestParam(required = false) String status, Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success("Punches retrieved", machineService.punches(deviceId, status, pageable)));
    }

    @GetMapping("/{deviceId}/health")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:VIEW')")
    @Operation(summary = "A machine's recent contact times")
    public ResponseEntity<ApiResponse<List<DeviceHealthPoint>>> health(
            @PathVariable Long deviceId, @RequestParam(defaultValue = "24") int hours) {
        return ResponseEntity.ok(ApiResponse.success("Health retrieved", machineService.health(deviceId, hours)));
    }

    @GetMapping("/inbox/review")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:VIEW')")
    @Operation(summary = "Punches waiting for a person", description = "Refused by a rule (locked month, inactive employee) or failed repeatedly")
    public ResponseEntity<ApiResponse<List<InboxPunchResponse>>> needingReview(@RequestParam(defaultValue = "100") int limit) {
        return ResponseEntity.ok(ApiResponse.success("Punches retrieved", machineService.needingReview(limit)));
    }

    @GetMapping("/inbox/unreadable")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:VIEW')")
    @Operation(summary = "Lines a machine sent that could not be read", description = "Kept as received so none is lost")
    public ResponseEntity<ApiResponse<List<com.jeevantech.payroll.dto.response.tams.RejectedLineResponse>>> unreadable(
            @RequestParam(defaultValue = "100") int limit) {
        return ResponseEntity.ok(ApiResponse.success("Lines retrieved", machineService.unreadableLines(limit)));
    }

    @PostMapping("/inbox/unreadable/{lineId}/dismiss")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:UPDATE')")
    @Operation(summary = "Mark an unreadable line as looked at")
    public ResponseEntity<ApiResponse<Void>> dismissUnreadable(@PathVariable Long lineId) {
        machineService.dismissUnreadable(lineId);
        return ResponseEntity.ok(ApiResponse.success("Line marked as looked at", null));
    }

    @PostMapping("/inbox/retry-failed")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:UPDATE')")
    @Operation(summary = "Try every failed punch again", description = "Only punches that failed because of a system problem; held ones are left for a person")
    public ResponseEntity<ApiResponse<Integer>> retryFailedPunches() {
        return ResponseEntity.ok(ApiResponse.success("Failed punches queued again", machineService.retryFailedPunches()));
    }

    @PostMapping("/inbox/{inboxId}/retry")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:UPDATE')")
    @Operation(summary = "Try a held punch again")
    public ResponseEntity<ApiResponse<Void>> retryPunch(@PathVariable Long inboxId) {
        machineService.retryPunch(inboxId);
        return ResponseEntity.ok(ApiResponse.success("Punch queued again", null));
    }
}

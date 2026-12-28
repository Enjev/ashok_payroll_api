package com.jeevantech.payroll.service.attendance.push;

import com.jeevantech.payroll.dto.request.tams.MachineApproveRequest;
import com.jeevantech.payroll.dto.request.tams.MachineCommandRequest;
import com.jeevantech.payroll.dto.request.tams.MachinePreRegisterRequest;
import com.jeevantech.payroll.dto.response.tams.DeviceResponse;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.entity.tams.DeviceCommand;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceLogRepository;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import com.jeevantech.payroll.repository.tams.DeviceCommandRepository;
import com.jeevantech.payroll.repository.tams.DeviceHeartbeatRepository;
import com.jeevantech.payroll.repository.tams.DevicePunchInboxRepository;
import com.jeevantech.payroll.service.attendance.PunchDirectionResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * <h1>A machine moves through its life one allowed step at a time, and is never deleted</h1>
 */
@DisplayName("Machine administration")
class AttendanceMachineServiceTest {

    private AttendanceDeviceRepository devices;
    private MasterBranchRepository branches;
    private DevicePunchInboxRepository inbox;
    private DeviceCommandRepository commands;
    private DeviceEventLog events;
    private PunchDirectionResolver resolver;
    private AttendanceMachineService service;

    private MasterBranch branch;

    @BeforeEach
    void setUp() {
        devices = mock(AttendanceDeviceRepository.class);
        branches = mock(MasterBranchRepository.class);
        inbox = mock(DevicePunchInboxRepository.class);
        commands = mock(DeviceCommandRepository.class);
        events = mock(DeviceEventLog.class);
        resolver = mock(PunchDirectionResolver.class);
        service = new AttendanceMachineService(devices, branches, inbox, commands,
                mock(DeviceHeartbeatRepository.class), mock(AttendanceDeviceLogRepository.class), events, resolver,
                mock(com.jeevantech.payroll.repository.tams.DeviceRejectedLineRepository.class));
        branch = new MasterBranch();
        branch.setBranchId(2);
        branch.setBranchName("Main Plant");
        when(branches.findById(2)).thenReturn(Optional.of(branch));
        when(devices.save(any(AttendanceDevice.class))).thenAnswer(inv -> {
            AttendanceDevice d = inv.getArgument(0);
            if (d.getDeviceId() == null) {
                d.setDeviceId(50L);
            }
            return d;
        });
        when(commands.save(any(DeviceCommand.class))).thenAnswer(inv -> {
            DeviceCommand c = inv.getArgument(0);
            c.setCommandId(1L);
            return c;
        });
    }

    private AttendanceDevice machine(String status) {
        AttendanceDevice d = AttendanceDevice.builder()
                .deviceId(7L).deviceName("New machine SN1").esslSerial("SN1")
                .deviceKind(AttendanceDevice.Kind.ESSL).status(status)
                .isActive(AttendanceDevice.Status.APPROVED.equals(status))
                .lastSeenIp("4.4.4.4").lastSeenAt(ZonedDateTime.now()).build();
        when(devices.findById(7L)).thenReturn(Optional.of(d));
        return d;
    }

    private static MachineApproveRequest approval() {
        return MachineApproveRequest.builder().deviceName("Gate 1").branchId(2).deviceType("IN")
                .deviceTimezone("Asia/Kolkata").locationId("MAIN").serialVerified(true).build();
    }

    // ── approve ──────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("approving a discovered machine names it, assigns it, remembers its address and records who approved")
    void approve() {
        AttendanceDevice d = machine(AttendanceDevice.Status.DISCOVERED);
        DeviceResponse r = service.approve(7L, approval());

        assertEquals(AttendanceDevice.Status.APPROVED, d.getStatus());
        assertTrue(d.getIsActive());
        assertEquals("Gate 1", d.getDeviceName());
        assertSame(branch, d.getBranch());
        assertEquals("IN", d.getDeviceType());
        assertEquals("4.4.4.4", d.getKnownIp());
        assertNotNull(d.getApprovedAt());
        assertFalse(d.getPushProcessingEnabled(), "punch processing stays off until switched on");
        assertEquals("APPROVED", r.getStatus());
        verify(events).record(eq(d), eq("APPROVED"), any());
        verify(resolver).invalidateCache();
    }

    @Test
    @DisplayName("a rejected machine can be approved later")
    void reapprove() {
        AttendanceDevice d = machine(AttendanceDevice.Status.REJECTED);
        service.approve(7L, approval());
        assertEquals(AttendanceDevice.Status.APPROVED, d.getStatus());
    }

    @Test
    @DisplayName("only a machine waiting for approval can be approved")
    void approveWrongState() {
        for (String s : List.of("APPROVED", "SUSPENDED", "ARCHIVED")) {
            machine(s);
            assertThrows(ValidationException.class, () -> service.approve(7L, approval()), s);
        }
    }

    @Test
    @DisplayName("a made-up time zone is refused")
    void badZone() {
        machine(AttendanceDevice.Status.DISCOVERED);
        MachineApproveRequest r = approval();
        r.setDeviceTimezone("Mars/Olympus");
        assertThrows(ValidationException.class, () -> service.approve(7L, r));
    }

    @Test
    @DisplayName("a kiosk cannot be put through machine approval")
    void kiosk() {
        AttendanceDevice d = machine(AttendanceDevice.Status.DISCOVERED);
        d.setDeviceKind(AttendanceDevice.Kind.KIOSK);
        assertThrows(ValidationException.class, () -> service.approve(7L, approval()));
    }

    @Test
    @DisplayName("an unknown branch is refused")
    void unknownBranch() {
        machine(AttendanceDevice.Status.DISCOVERED);
        MachineApproveRequest r = approval();
        r.setBranchId(99);
        assertThrows(com.jeevantech.payroll.exception.ResourceNotFoundException.class, () -> service.approve(7L, r));
    }

    // ── reject / suspend / resume / archive / restore ───────────────────────────────────────

    @Test
    @DisplayName("reject, suspend, resume, archive and restore each move a machine one allowed step")
    void lifecycle() {
        AttendanceDevice d = machine(AttendanceDevice.Status.DISCOVERED);
        service.reject(7L, "not ours");
        assertEquals(AttendanceDevice.Status.REJECTED, d.getStatus());
        assertEquals("not ours", d.getStatusReason());

        d.setStatus(AttendanceDevice.Status.APPROVED);
        d.setIsActive(true);
        service.suspend(7L, "repair");
        assertEquals(AttendanceDevice.Status.SUSPENDED, d.getStatus());
        assertFalse(d.getIsActive());

        service.resume(7L);
        assertEquals(AttendanceDevice.Status.APPROVED, d.getStatus());
        assertTrue(d.getIsActive());
        assertNull(d.getStatusReason());

        d.setPushProcessingEnabled(true);
        service.archive(7L, "replaced");
        assertEquals(AttendanceDevice.Status.ARCHIVED, d.getStatus());
        assertFalse(d.getPushProcessingEnabled(), "an archived machine stops feeding attendance");

        when(devices.findByEsslSerialIgnoreCase("SN1")).thenReturn(List.of(d));
        service.restore(7L);
        assertEquals(AttendanceDevice.Status.SUSPENDED, d.getStatus(), "restored machines come back paused");
    }

    @Test
    @DisplayName("steps out of order are refused")
    void badTransitions() {
        machine(AttendanceDevice.Status.APPROVED);
        assertThrows(ValidationException.class, () -> service.reject(7L, null));
        assertThrows(ValidationException.class, () -> service.resume(7L));
        assertThrows(ValidationException.class, () -> service.restore(7L));
        machine(AttendanceDevice.Status.DISCOVERED);
        assertThrows(ValidationException.class, () -> service.suspend(7L, null));
    }

    @Test
    @DisplayName("archiving an already archived machine changes nothing")
    void archiveTwice() {
        machine(AttendanceDevice.Status.ARCHIVED);
        service.archive(7L, null);
        verify(events, never()).record(any(), eq("ARCHIVED"), any());
    }

    @Test
    @DisplayName("a machine cannot be restored while another live machine holds its serial")
    void restoreClash() {
        AttendanceDevice archived = machine(AttendanceDevice.Status.ARCHIVED);
        AttendanceDevice replacement = AttendanceDevice.builder().deviceId(8L).esslSerial("SN1")
                .status(AttendanceDevice.Status.APPROVED).build();
        when(devices.findByEsslSerialIgnoreCase("SN1")).thenReturn(List.of(archived, replacement));
        assertThrows(DuplicateResourceException.class, () -> service.restore(7L));
    }

    // ── punch processing switch ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("punch processing can only be switched on for an approved machine that has a branch")
    void processingSwitch() {
        AttendanceDevice d = machine(AttendanceDevice.Status.DISCOVERED);
        assertThrows(ValidationException.class, () -> service.setProcessing(7L, true, java.time.LocalDate.now()));

        d.setStatus(AttendanceDevice.Status.APPROVED);
        assertThrows(ValidationException.class, () -> service.setProcessing(7L, true, java.time.LocalDate.now()), "no branch yet");

        d.setBranch(branch);
        assertThrows(ValidationException.class, () -> service.setProcessing(7L, true, null), "needs a date");
        assertThrows(ValidationException.class,
                () -> service.setProcessing(7L, true, java.time.LocalDate.now().plusDays(5)), "not in the future");
        java.time.LocalDate from = java.time.LocalDate.now().minusDays(3);
        service.setProcessing(7L, true, from);
        assertTrue(d.getPushProcessingEnabled());
        assertEquals(from, d.getPushCountFrom());
        verify(inbox).skipPendingBefore(7L, from.atStartOfDay());
        verify(inbox).restoreSkippedFrom(7L, from.atStartOfDay());
        verify(events).record(eq(d), eq("PROCESSING_ON"), any());

        d.setStatus(AttendanceDevice.Status.SUSPENDED);
        service.setProcessing(7L, false, null);
        assertFalse(d.getPushProcessingEnabled(), "switching off is always allowed");
    }

    // ── address ──────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("accepting the new address clears the alert")
    void acceptIp() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        d.setKnownIp("1.1.1.1");
        d.setLastSeenIp("2.2.2.2");
        assertThrows(ValidationException.class, () -> service.acceptCurrentIp(7L, "3.3.3.3"), "moved again since it was shown");
        assertEquals("1.1.1.1", d.getKnownIp());
        service.acceptCurrentIp(7L, "2.2.2.2");
        verify(inbox).releaseHeldFromAddress(7L, "2.2.2.2");
        assertEquals("2.2.2.2", d.getKnownIp());
        assertFalse(MachineMapper.ipChanged(d));
    }

    // ── pre-registration ─────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("a machine added by serial is approved from the start and has not called yet")
    void preRegister() {
        when(devices.findByEsslSerialIgnoreCase("PGG123")).thenReturn(List.of());
        DeviceResponse r = service.preRegister(MachinePreRegisterRequest.builder()
                .esslSerial("PGG123").deviceName("Canteen").branchId(2).deviceType("IN_AND_OUT").build());

        ArgumentCaptor<AttendanceDevice> saved = ArgumentCaptor.forClass(AttendanceDevice.class);
        verify(devices).save(saved.capture());
        AttendanceDevice d = saved.getValue();
        assertEquals(AttendanceDevice.Status.APPROVED, d.getStatus());
        assertEquals(AttendanceDevice.Kind.ESSL, d.getDeviceKind());
        assertEquals("essl_pgg123", d.getDeviceUsername());
        assertNull(d.getLastSeenAt());
        assertNull(d.getPasswordHash(), "a machine has no kiosk login");
        assertEquals("NEVER_CONNECTED", r.getConnectionState());
    }

    @Test
    @DisplayName("a serial that already has a live machine cannot be added again, but an archived one does not block it")
    void preRegisterDuplicate() {
        AttendanceDevice live = AttendanceDevice.builder().deviceId(1L).esslSerial("PGG123")
                .status(AttendanceDevice.Status.APPROVED).build();
        when(devices.findByEsslSerialIgnoreCase("PGG123")).thenReturn(List.of(live));
        MachinePreRegisterRequest req = MachinePreRegisterRequest.builder()
                .esslSerial("PGG123").deviceName("X").branchId(2).deviceType("IN").build();
        assertThrows(DuplicateResourceException.class, () -> service.preRegister(req));

        live.setStatus(AttendanceDevice.Status.ARCHIVED);
        assertDoesNotThrow(() -> service.preRegister(req));
    }

    // ── commands ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("a resend request defaults to the last three days and is queued for the machine")
    void resendDefault() {
        machine(AttendanceDevice.Status.APPROVED);
        service.queueCommand(7L, MachineCommandRequest.builder().commandType("SYNC_LOGS").build());
        ArgumentCaptor<DeviceCommand> c = ArgumentCaptor.forClass(DeviceCommand.class);
        verify(commands).save(c.capture());
        assertEquals("SYNC_LOGS", c.getValue().getCommandType());
        assertEquals(DeviceCommand.QUEUED, c.getValue().getStatus());
        assertNotNull(c.getValue().getPayload());
        assertTrue(c.getValue().getPayload().contains("|"));
    }

    @Test
    @DisplayName("a resend request with a backwards or oversized period is refused")
    void resendLimits() {
        machine(AttendanceDevice.Status.APPROVED);
        LocalDateTime now = LocalDateTime.now();
        assertThrows(ValidationException.class, () -> service.queueCommand(7L, MachineCommandRequest.builder()
                .commandType("SYNC_LOGS").fromTime(now).toTime(now.minusDays(1)).build()));
        assertThrows(ValidationException.class, () -> service.queueCommand(7L, MachineCommandRequest.builder()
                .commandType("SYNC_LOGS").fromTime(now.minusDays(60)).toTime(now).build()));
    }

    @Test
    @DisplayName("commands go only to machines in use")
    void commandsOnlyInUse() {
        for (String s : List.of("DISCOVERED", "REJECTED", "ARCHIVED")) {
            machine(s);
            assertThrows(ValidationException.class,
                    () -> service.queueCommand(7L, MachineCommandRequest.builder().commandType("REBOOT").build()), s);
        }
        machine(AttendanceDevice.Status.SUSPENDED);
        assertDoesNotThrow(() -> service.queueCommand(7L, MachineCommandRequest.builder().commandType("INFO").build()));
    }

    // ── held punches ─────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("only a punch waiting for review can be sent back for another try")
    void retry() {
        when(inbox.resetForRetry(1L)).thenReturn(1);
        when(inbox.resetForRetry(2L)).thenReturn(0);
        assertDoesNotThrow(() -> service.retryPunch(1L));
        assertThrows(ValidationException.class, () -> service.retryPunch(2L));
    }
}

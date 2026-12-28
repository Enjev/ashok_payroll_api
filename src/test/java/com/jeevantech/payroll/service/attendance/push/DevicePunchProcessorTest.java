package com.jeevantech.payroll.service.attendance.push;

import com.jeevantech.payroll.dto.request.tams.PunchRequest;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.entity.tams.DevicePunchInbox;
import com.jeevantech.payroll.entity.tams.EmpAttendUnregisteredPunch;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.tams.DevicePunchInboxRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendRawPunchRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendUnregisteredPunchRepository;
import com.jeevantech.payroll.service.attendance.AttendanceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * <h1>A stored punch ends in exactly one honest state</h1>
 *
 * <p>The inbox exists so that no punch is lost between a machine and attendance. These tests pin what
 * happens to a stored punch afterwards: recorded once, recognised as already recorded, held when the
 * employee is unknown, set aside for a person when a rule refuses it, and retried (a bounded number
 * of times) when something else goes wrong.
 */
@DisplayName("Inbox processing")
class DevicePunchProcessorTest {

    private DevicePunchInboxRepository inbox;
    private EmpMasterRepository employees;
    private EmpAttendRawPunchRepository rawPunches;
    private EmpAttendUnregisteredPunchRepository unregistered;
    private AttendanceService attendance;
    private DevicePunchProcessor processor;

    private DevicePunchInbox row;
    private int originalAttempts = 0;

    private static DevicePunchInbox copyOf(DevicePunchInbox r, int attempts) {
        return DevicePunchInbox.builder().inboxId(r.getInboxId()).device(r.getDevice()).pin(r.getPin())
                .deviceTime(r.getDeviceTime()).punchTime(r.getPunchTime()).statusCode(r.getStatusCode())
                .rawLine(r.getRawLine()).attempts(attempts).build();
    }

    private DevicePunchInbox savedFailure() {
        ArgumentCaptor<DevicePunchInbox> c = ArgumentCaptor.forClass(DevicePunchInbox.class);
        verify(inbox, atLeastOnce()).save(c.capture());
        return c.getValue();
    }

    @BeforeEach
    void setUp() {
        inbox = mock(DevicePunchInboxRepository.class);
        employees = mock(EmpMasterRepository.class);
        rawPunches = mock(EmpAttendRawPunchRepository.class);
        unregistered = mock(EmpAttendUnregisteredPunchRepository.class);
        attendance = mock(AttendanceService.class);
        PlatformTransactionManager tm = mock(PlatformTransactionManager.class);
        when(tm.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        processor = new DevicePunchProcessor(inbox, employees, rawPunches, unregistered, attendance, tm);

        MasterBranch branch = new MasterBranch();
        branch.setBranchId(3);
        AttendanceDevice device = AttendanceDevice.builder()
                .deviceId(5L).esslSerial("SN100").deviceNo(6).branch(branch)
                .status(AttendanceDevice.Status.APPROVED).deviceKind(AttendanceDevice.Kind.ESSL).build();
        row = DevicePunchInbox.builder()
                .inboxId(42L).device(device).pin("1001")
                .deviceTime(LocalDateTime.of(2026, 12, 23, 9, 0, 5))
                .punchTime(LocalDateTime.of(2026, 12, 23, 9, 0, 5))
                .statusCode("0").rawLine("raw").build();
        when(inbox.claim(42L)).thenReturn(Optional.of(row));
        // After a rollback the database still holds the row as it was, so the failure path reads a fresh copy.
        when(inbox.findById(42L)).thenAnswer(inv -> Optional.of(copyOf(row, originalAttempts)));
        when(employees.existsById("1001")).thenReturn(true);
    }

    @Test
    @DisplayName("a known employee's punch is recorded once, with the machine's identity, and marked processed")
    void recorded() {
        processor.processOne(42L);

        ArgumentCaptor<PunchRequest> req = ArgumentCaptor.forClass(PunchRequest.class);
        verify(attendance).recordPunch(req.capture());
        assertEquals("1001", req.getValue().getEmpNo());
        assertEquals(3, req.getValue().getBranchId());
        assertEquals("IN", req.getValue().getPunchDirection());
        assertEquals("eSSL-SN100", req.getValue().getDeviceId());
        assertEquals("ESSL", req.getValue().getPunchSource());
        assertEquals(row.getPunchTime(), req.getValue().getPunchTime());
        assertEquals(DevicePunchInbox.PROCESSED, row.getProcessingStatus());
        assertNotNull(row.getProcessedAt());
        assertEquals(1, row.getAttempts());
    }

    @Test
    @DisplayName("status 1 is recorded as an OUT")
    void outDirection() {
        row.setStatusCode("1");
        processor.processOne(42L);
        ArgumentCaptor<PunchRequest> req = ArgumentCaptor.forClass(PunchRequest.class);
        verify(attendance).recordPunch(req.capture());
        assertEquals("OUT", req.getValue().getPunchDirection());
    }

    @Test
    @DisplayName("a punch the old sync agent already recorded is not recorded twice")
    void duplicateOfAgentFeed() {
        when(rawPunches.existsByEmployee_EmpNoAndPunchTimeAndDeviceIdIn(eq("1001"), eq(row.getPunchTime()), anyCollection()))
                .thenReturn(true);
        processor.processOne(42L);
        verify(attendance, never()).recordPunch(any());
        assertEquals(DevicePunchInbox.DUPLICATE, row.getProcessingStatus());
    }

    @Test
    @DisplayName("the already-recorded check covers the serial and the numeric machine id, with and without the eSSL- prefix")
    void duplicateIds() {
        var ids = DevicePunchProcessor.knownDeviceIds(row.getDevice());
        assertTrue(ids.containsAll(List.of("eSSL-SN100", "SN100", "eSSL-6", "6")));
    }

    @Test
    @DisplayName("an unknown employee number is held in the unregistered list, not lost and not guessed at")
    void unknownEmployee() {
        when(employees.existsById("1001")).thenReturn(false);
        when(unregistered.findByEmployeeCodeInAndPunchTimeBetween(any(), any(), any())).thenReturn(List.of());

        processor.processOne(42L);

        ArgumentCaptor<EmpAttendUnregisteredPunch> staged = ArgumentCaptor.forClass(EmpAttendUnregisteredPunch.class);
        verify(unregistered).save(staged.capture());
        assertEquals("1001", staged.getValue().getEmployeeCode());
        assertEquals("SN100", staged.getValue().getDeviceSerial());
        verify(attendance, never()).recordPunch(any());
        assertEquals(DevicePunchInbox.UNMATCHED, row.getProcessingStatus());
    }

    @Test
    @DisplayName("an unknown employee already held is not held a second time")
    void unknownEmployeeAlreadyHeld() {
        when(employees.existsById("1001")).thenReturn(false);
        when(unregistered.findByEmployeeCodeInAndPunchTimeBetween(any(), any(), any()))
                .thenReturn(List.of(new EmpAttendUnregisteredPunch()));
        processor.processOne(42L);
        verify(unregistered, never()).save(any());
        assertEquals(DevicePunchInbox.UNMATCHED, row.getProcessingStatus());
    }

    @Test
    @DisplayName("a locked month sets the punch aside for a person; it is not retried and not dropped")
    void lockedMonth() {
        when(attendance.recordPunch(any())).thenThrow(new ValidationException("December 2026 is locked"));
        processor.processOne(42L);
        DevicePunchInbox saved = savedFailure();
        assertEquals(DevicePunchInbox.REVIEW, saved.getProcessingStatus());
        assertTrue(saved.getMessage().contains("locked"));
    }

    @Test
    @DisplayName("a rule refusal that surfaces wrapped is still recognised")
    void wrappedRule() {
        when(attendance.recordPunch(any())).thenThrow(
                new RuntimeException("flush failed", new ValidationException("Month is locked")));
        processor.processOne(42L);
        DevicePunchInbox saved = savedFailure();
        assertEquals(DevicePunchInbox.REVIEW, saved.getProcessingStatus());
        assertEquals("Month is locked", saved.getMessage());
    }

    @Test
    @DisplayName("any other failure leaves the punch pending to try again later, without showing internal error text")
    void transientFailure() {
        when(attendance.recordPunch(any())).thenThrow(new IllegalStateException("database hiccup"));
        processor.processOne(42L);
        DevicePunchInbox saved = savedFailure();
        assertEquals(DevicePunchInbox.PENDING, saved.getProcessingStatus());
        assertEquals(1, saved.getAttempts());
        assertFalse(saved.getMessage().contains("hiccup"));
        assertTrue(saved.getMessage().contains("PUNCH-42"), saved.getMessage());
        assertTrue(saved.getNextAttemptAt().isAfter(java.time.ZonedDateTime.now().plusSeconds(50)));
    }

    @Test
    @DisplayName("after the last failed try the punch is marked ERROR and left for a person")
    void givesUp() {
        originalAttempts = DevicePunchProcessor.MAX_ATTEMPTS - 1;
        when(attendance.recordPunch(any())).thenThrow(new IllegalStateException("still broken"));
        processor.processOne(42L);
        assertEquals(DevicePunchInbox.ERROR, savedFailure().getProcessingStatus());
    }

    @Test
    @DisplayName("a row someone else already took, or that is no longer pending, is left alone")
    void notClaimable() {
        when(inbox.claim(7L)).thenReturn(Optional.empty());
        processor.processOne(7L);
        verify(attendance, never()).recordPunch(any());
    }

    @Test
    @DisplayName("a pass works through the next batch in order and counts it")
    void pass() {
        when(inbox.nextProcessable(anyInt())).thenReturn(List.of(42L));
        assertEquals(1, processor.processPending());
        verify(attendance).recordPunch(any());
    }

    private static int anyInt() {
        return org.mockito.ArgumentMatchers.anyInt();
    }
}

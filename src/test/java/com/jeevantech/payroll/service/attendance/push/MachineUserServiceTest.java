package com.jeevantech.payroll.service.attendance.push;

import com.jeevantech.payroll.dto.request.tams.FingerprintCopyRequest;
import com.jeevantech.payroll.dto.response.tams.FingerprintCopyResponse;
import com.jeevantech.payroll.dto.response.tams.MachineUsersResponse;
import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.entity.tams.DeviceCommand;
import com.jeevantech.payroll.entity.tams.DeviceFingerprint;
import com.jeevantech.payroll.entity.tams.DeviceUser;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import com.jeevantech.payroll.repository.tams.DeviceCommandRepository;
import com.jeevantech.payroll.repository.tams.DeviceFingerprintRepository;
import com.jeevantech.payroll.repository.tams.DeviceUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class MachineUserServiceTest {

    private AttendanceDeviceRepository devices;
    private DeviceCommandRepository commands;
    private DeviceUserRepository users;
    private DeviceFingerprintRepository prints;
    private JdbcTemplate jdbc;
    private MachineUserService service;
    private final List<DeviceCommand> queued = new ArrayList<>();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        devices = mock(AttendanceDeviceRepository.class);
        commands = mock(DeviceCommandRepository.class);
        users = mock(DeviceUserRepository.class);
        prints = mock(DeviceFingerprintRepository.class);
        jdbc = mock(JdbcTemplate.class);
        service = new MachineUserService(devices, commands, users, prints, mock(DeviceEventLog.class), jdbc);
        when(commands.save(any(DeviceCommand.class))).thenAnswer(inv -> {
            DeviceCommand c = inv.getArgument(0);
            queued.add(c);
            return c;
        });
        when(users.save(any(DeviceUser.class))).thenAnswer(inv -> inv.getArgument(0));
        when(prints.save(any(DeviceFingerprint.class))).thenAnswer(inv -> inv.getArgument(0));
        when(users.findByDeviceIdAndPin(anyLong(), anyString())).thenReturn(Optional.empty());
        when(prints.findByDeviceIdAndPinAndFingerIndex(anyLong(), anyString(), any())).thenReturn(Optional.empty());
        when(jdbc.query(anyString(), any(RowMapper.class))).thenReturn(List.of(
                new MachineUserService.Employee("240", "RAVI KUMAR", "ACTIVE", "Weaving", "Operator", 1, "UNIT-1"),
                new MachineUserService.Employee("11506", "MEENA", null, "Office", "Clerk", 1, "UNIT-1"),
                new MachineUserService.Employee("900", "LEFT LONG AGO", "INACTIVE", "Office", "Clerk", 1, "UNIT-1")));
        machine(7L, AttendanceDevice.Status.APPROVED);
        machine(8L, AttendanceDevice.Status.APPROVED);
    }

    private AttendanceDevice machine(Long id, String status) {
        AttendanceDevice d = AttendanceDevice.builder().deviceId(id).deviceName("M" + id).esslSerial("SN" + id)
                .deviceKind(AttendanceDevice.Kind.ESSL).status(status).build();
        when(devices.findById(id)).thenReturn(Optional.of(d));
        return d;
    }

    @Test
    @DisplayName("adding employees puts their payroll name on the machine, keeping an existing card and admin level")
    void addEmployees() {
        when(users.findByDeviceIdAndPinIn(eq(7L), anyCollection())).thenReturn(List.of(
                DeviceUser.builder().deviceId(7L).pin("11506").privilege(14).card("12345").build()));
        assertEquals(2, service.addEmployees(7L, List.of("240", " 11506 ", "240")));
        assertEquals(2, queued.size());
        assertEquals("240|RAVI KUMAR|0|", queued.get(0).getPayload());
        assertEquals("11506|MEENA|14|12345", queued.get(1).getPayload());
        assertEquals(DeviceCommand.SET_USER, queued.get(0).getCommandType());
    }

    @Test
    @DisplayName("an unknown employee number is refused, and nothing is queued")
    void addUnknown() {
        ValidationException e = assertThrows(ValidationException.class, () -> service.addEmployees(7L, List.of("240", "777")));
        assertTrue(e.getMessage().contains("777"));
        assertTrue(queued.isEmpty());
    }

    @Test
    @DisplayName("an administrator on the machine is never removed from here")
    void removeRefusesAdmins() {
        when(users.findByDeviceIdAndPinIn(eq(7L), anyCollection())).thenReturn(List.of(
                DeviceUser.builder().deviceId(7L).pin("240").privilege(0).build(),
                DeviceUser.builder().deviceId(7L).pin("1").privilege(14).build()));
        ValidationException e = assertThrows(ValidationException.class, () -> service.removeUsers(7L, List.of("240", "1")));
        assertTrue(e.getMessage().contains("administrator"));
        assertTrue(queued.isEmpty());
    }

    @Test
    @DisplayName("only people on the machine's list can be removed")
    void removeOnlyListed() {
        when(users.findByDeviceIdAndPinIn(eq(7L), anyCollection())).thenReturn(List.of(
                DeviceUser.builder().deviceId(7L).pin("240").privilege(0).build()));
        assertThrows(ValidationException.class, () -> service.removeUsers(7L, List.of("240", "11506")));
        assertEquals(1, service.removeUsers(7L, List.of("240")));
        assertEquals(DeviceCommand.DELETE_USER, queued.get(0).getCommandType());
        assertEquals("240", queued.get(0).getPayload());
    }

    @Test
    @DisplayName("a machine that is not approved is sent nothing")
    void notApproved() {
        machine(9L, AttendanceDevice.Status.DISCOVERED);
        assertThrows(ValidationException.class, () -> service.refreshUsers(9L));
        assertThrows(ValidationException.class, () -> service.addEmployees(9L, List.of("240")));
        assertTrue(queued.isEmpty());
    }

    @Test
    @DisplayName("the list is not asked for twice while the machine has not answered")
    void refreshOnce() {
        when(commands.existsByDeviceDeviceIdAndCommandTypeAndStatusIn(eq(7L), eq(DeviceCommand.QUERY_USERS), anyCollection()))
                .thenReturn(true);
        assertThrows(ValidationException.class, () -> service.refreshUsers(7L));
    }

    @Test
    @DisplayName("copying adds each person to the target, then writes each finger; people without fingerprints are listed")
    void copy() {
        when(prints.findByDeviceIdAndPinInOrderByPinAscFingerIndexAsc(eq(7L), anyCollection())).thenReturn(List.of(
                DeviceFingerprint.builder().fingerprintId(101L).deviceId(7L).pin("240").fingerIndex(5).template("x").build(),
                DeviceFingerprint.builder().fingerprintId(102L).deviceId(7L).pin("240").fingerIndex(6).template("x").build()));
        when(users.findByDeviceIdAndPinIn(eq(7L), anyCollection())).thenReturn(List.of(
                DeviceUser.builder().deviceId(7L).pin("240").card("555").privilege(14).build()));
        when(users.findByDeviceIdAndPinIn(eq(8L), anyCollection())).thenReturn(List.of());

        FingerprintCopyResponse r = service.copyFingerprints(FingerprintCopyRequest.builder()
                .fromDeviceId(7L).toDeviceIds(List.of(8L)).empNos(List.of("240", "11506")).build());

        assertEquals(1, r.getPeople());
        assertEquals(1, r.getUsersQueued());
        assertEquals(2, r.getFingerprintsQueued());
        assertEquals(List.of("11506"), r.getWithoutFingerprints());
        assertEquals(3, queued.size());
        // The person is a normal user on the new machine, even if an administrator on the source; the card goes with them.
        assertEquals("240|RAVI KUMAR|0|555", queued.get(0).getPayload());
        assertEquals("fp:101:240:5", queued.get(1).getPayload());
        assertEquals("fp:102:240:6", queued.get(2).getPayload());
        assertTrue(queued.stream().allMatch(c -> c.getDevice().getDeviceId().equals(8L)));
    }

    @Test
    @DisplayName("copying is refused to the same machine, and when no fingerprint has been read")
    void copyRefused() {
        assertThrows(ValidationException.class, () -> service.copyFingerprints(FingerprintCopyRequest.builder()
                .fromDeviceId(7L).toDeviceIds(List.of(7L)).empNos(List.of("240")).build()));
        when(prints.findByDeviceIdAndPinInOrderByPinAscFingerIndexAsc(eq(7L), anyCollection())).thenReturn(List.of());
        assertThrows(ValidationException.class, () -> service.copyFingerprints(FingerprintCopyRequest.builder()
                .fromDeviceId(7L).toDeviceIds(List.of(8L)).empNos(List.of("240")).build()));
        assertTrue(queued.isEmpty());
    }

    @Test
    @DisplayName("an upload stores people and fingerprints for the machine that sent them")
    void ingest() {
        AttendanceDevice d = devices.findById(7L).orElseThrow();
        String tmp = java.util.Base64.getEncoder().encodeToString(new byte[30]);
        int lines = service.ingest(d, "OPERLOG", "USER PIN=240\tName=Ravi\tPri=0\nFP PIN=240\tFID=1\tSize=30\tValid=1\tTMP=" + tmp
                + "\nOPLOG 1\t2\t3");
        assertEquals(3, lines);
        ArgumentCaptor<DeviceUser> u = ArgumentCaptor.forClass(DeviceUser.class);
        verify(users, atLeastOnce()).save(u.capture());
        assertEquals("Ravi", u.getAllValues().get(0).getName());
        ArgumentCaptor<DeviceFingerprint> f = ArgumentCaptor.forClass(DeviceFingerprint.class);
        verify(prints).save(f.capture());
        assertEquals(7L, f.getValue().getDeviceId());
        assertEquals(1, f.getValue().getFingerIndex());
        assertEquals(tmp, f.getValue().getTemplate());
    }

    @Test
    @DisplayName("results keep the list in step: a removal deletes the person and their fingerprints")
    void results() {
        AttendanceDevice d = devices.findById(7L).orElseThrow();
        service.onResult(d, DeviceCommand.builder().commandType(DeviceCommand.DELETE_USER).payload("240").build(), true);
        verify(users).deleteOne(7L, "240");
        verify(prints).deleteForPin(7L, "240");

        service.onResult(d, DeviceCommand.builder().commandType(DeviceCommand.DELETE_USER).payload("241").build(), false);
        verify(users, never()).deleteOne(7L, "241");

        ZonedDateTime sent = ZonedDateTime.now().minusMinutes(1);
        service.onResult(d, DeviceCommand.builder().commandType(DeviceCommand.QUERY_USERS).sentAt(sent).build(), true);
        verify(users).deleteNotSeenSince(7L, sent.minusSeconds(5));
    }

    @Test
    @DisplayName("the people list matches payroll and lists active employees who are not on the machine")
    void list() {
        when(users.findByDeviceId(7L)).thenReturn(List.of(
                DeviceUser.builder().deviceId(7L).pin("11506").name("MEENA").privilege(0).build(),
                DeviceUser.builder().deviceId(7L).pin("5").name("Old").privilege(14).build()));
        when(prints.countByPin(7L)).thenReturn(List.<Object[]>of(new Object[]{"11506", 2L}));
        when(commands.findByDeviceDeviceIdAndStatusIn(eq(7L), anyCollection())).thenReturn(List.of(
                DeviceCommand.builder().commandType(DeviceCommand.SET_USER).payload("240|RAVI KUMAR|0|").build()));
        when(commands.findFirstByDeviceDeviceIdAndCommandTypeAndStatusOrderByCommandIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(Optional.empty());

        MachineUsersResponse r = service.machineUsers(7L);

        assertEquals(List.of("5", "11506"), r.getUsers().stream().map(MachineUsersResponse.Row::getPin).toList());
        assertTrue(r.getUsers().get(0).isAdmin());
        assertNull(r.getUsers().get(0).getEmployeeName());
        assertEquals(2, r.getUsers().get(1).getFingerprints());
        assertEquals("Office", r.getUsers().get(1).getDepartment());
        assertEquals(1, r.getMissing().size());
        assertEquals("240", r.getMissing().get(0).getEmpNo());
        assertEquals("ADDING", r.getMissing().get(0).getPending());
    }

    @Test
    @DisplayName("failure codes are explained in words")
    void problems() {
        assertTrue(MachineUserService.commandProblem(DeviceCommand.builder().resultCode("-1004").build()).contains("does not have"));
        assertEquals("The machine did not report back",
                MachineUserService.commandProblem(DeviceCommand.builder().resultText("The machine did not report back").build()));
    }

    @Test
    @DisplayName("command history says what each command does, in words")
    void labels() {
        assertEquals("Send punches again, 01-12-2026 12:00 AM to 26-12-2026 07:00 PM", AttendanceMachineService.label(
                DeviceCommand.builder().commandType(DeviceCommand.SYNC_LOGS).payload("2026-12-01 00:00:00|2026-12-26 19:00:00").build()));
        assertEquals("Add 240 (RAVI KUMAR)", AttendanceMachineService.label(
                DeviceCommand.builder().commandType(DeviceCommand.SET_USER).payload("240|RAVI KUMAR|0|").build()));
        assertEquals("Write fingerprint of 240 (finger 6)", AttendanceMachineService.label(
                DeviceCommand.builder().commandType(DeviceCommand.PUT_FINGERPRINT).payload("fp:9:240:6").build()));
        assertEquals("Remove 240", AttendanceMachineService.label(
                DeviceCommand.builder().commandType(DeviceCommand.DELETE_USER).payload("240").build()));
        assertEquals("Read the list of people", AttendanceMachineService.label(
                DeviceCommand.builder().commandType(DeviceCommand.QUERY_USERS).build()));
        assertEquals("Read finger 3 of 240", AttendanceMachineService.label(
                DeviceCommand.builder().commandType(DeviceCommand.QUERY_FINGERPRINTS).payload("240|3").build()));
        assertEquals("Read fingerprints of 240", AttendanceMachineService.label(
                DeviceCommand.builder().commandType(DeviceCommand.QUERY_FINGERPRINTS).payload("240").build()));
    }

    @Test
    @DisplayName("reading fingerprints asks for each finger 0 to 9, and skips people already being read")
    void fingerprintSweep() {
        when(commands.findByDeviceDeviceIdAndStatusIn(eq(7L), anyCollection())).thenReturn(List.of(
                DeviceCommand.builder().commandType(DeviceCommand.QUERY_FINGERPRINTS).payload("11506|4")
                        .status(DeviceCommand.SENT).build(),
                DeviceCommand.builder().commandType(DeviceCommand.QUERY_FINGERPRINTS).payload("77")
                        .status(DeviceCommand.QUEUED).build()));
        assertEquals(1, service.readFingerprints(7L, List.of("240", "11506", "77", "240")));
        assertEquals(10, queued.size());
        for (int f = 0; f < 10; f++) {
            assertEquals(DeviceCommand.QUERY_FINGERPRINTS, queued.get(f).getCommandType());
            assertEquals("240|" + f, queued.get(f).getPayload());
        }
        assertEquals("240", MachineUserService.pinOf(queued.get(3)));
    }
}

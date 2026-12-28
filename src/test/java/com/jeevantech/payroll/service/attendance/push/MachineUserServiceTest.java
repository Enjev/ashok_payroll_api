package com.jeevantech.payroll.service.attendance.push;

import com.jeevantech.payroll.dto.request.tams.FingerprintCopyRequest;
import com.jeevantech.payroll.entity.tams.DevicePersonCopy;
import com.jeevantech.payroll.dto.request.tams.PeopleCopyRequest;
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
import com.jeevantech.payroll.repository.tams.DevicePersonCopyRepository;
import com.jeevantech.payroll.repository.tams.DeviceFaceRepository;
import com.jeevantech.payroll.entity.tams.DeviceFace;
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
    private DevicePersonCopyRepository copyJobs;
    private DeviceFaceRepository faces;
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
        copyJobs = mock(DevicePersonCopyRepository.class);
        faces = mock(DeviceFaceRepository.class);
        when(faces.save(any(DeviceFace.class))).thenAnswer(inv -> inv.getArgument(0));
        when(faces.findByDeviceIdAndPinAndTemplateFormatAndBioTypeAndFaceNoAndFaceIndex(anyLong(), anyString(), anyString(),
                any(), any(), any())).thenReturn(Optional.empty());
        service = new MachineUserService(devices, commands, users, prints, mock(DeviceEventLog.class), jdbc, copyJobs, faces);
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

    // ── copying whole people ─────────────────────────────────────────────────────────────────

    private final List<DevicePersonCopy> jobs = new ArrayList<>();

    private void keepJobs() {
        when(copyJobs.save(any(DevicePersonCopy.class))).thenAnswer(inv -> {
            DevicePersonCopy j = inv.getArgument(0);
            if (!jobs.contains(j)) {
                jobs.add(j);
            }
            return j;
        });
    }

    private void onSource(DeviceUser... people) {
        when(users.findByDeviceIdAndPinIn(eq(7L), anyCollection())).thenReturn(List.of(people));
        for (DeviceUser u : people) {
            when(users.findByDeviceIdAndPin(7L, u.getPin())).thenReturn(Optional.of(u));
        }
    }

    @Test
    @DisplayName("copying people reads their fingers fresh, asks for the list when a password is unknown, and waits")
    void copyPeople() {
        keepJobs();
        onSource(DeviceUser.builder().deviceId(7L).pin("240").name("RAVI").privilege(14).card("123")
                        .hasPassword(true).password("4321").build(),
                DeviceUser.builder().deviceId(7L).pin("11506").name("MEENA").privilege(0).hasPassword(true).build());
        var r = service.copyPeople(PeopleCopyRequest.builder().fromDeviceId(7L).toDeviceIds(List.of(8L))
                .empNos(List.of("240", "11506")).build());
        assertEquals(2, r.getCopies());
        assertEquals(2, r.getFingerprintReads());
        assertTrue(r.isListRead());
        long reads = queued.stream().filter(c -> DeviceCommand.QUERY_FINGERPRINTS.equals(c.getCommandType())).count();
        assertEquals(20, reads);
        assertEquals(1, queued.stream().filter(c -> DeviceCommand.QUERY_USERS.equals(c.getCommandType())).count());
        assertTrue(queued.stream().allMatch(c -> c.getDevice().getDeviceId() == 7L), "nothing goes to the target yet");
        assertEquals(2, jobs.size());
        assertTrue(jobs.stream().allMatch(j -> DevicePersonCopy.WAITING.equals(j.getStatus()) && j.getCopyAdmin()));
    }

    @Test
    @DisplayName("copying refuses people not on the source's list, and copying a machine to itself")
    void copyPeopleRefused() {
        onSource(DeviceUser.builder().deviceId(7L).pin("240").build());
        ValidationException e = assertThrows(ValidationException.class, () -> service.copyPeople(PeopleCopyRequest.builder()
                .fromDeviceId(7L).toDeviceIds(List.of(8L)).empNos(List.of("240", "999")).build()));
        assertTrue(e.getMessage().contains("999"), e.getMessage());
        assertThrows(ValidationException.class, () -> service.copyPeople(PeopleCopyRequest.builder()
                .fromDeviceId(7L).toDeviceIds(List.of(7L)).empNos(List.of("240")).build()));
        assertTrue(queued.isEmpty());
    }

    private DevicePersonCopy waitingJob(boolean copyAdmin, ZonedDateTime created) {
        DevicePersonCopy j = DevicePersonCopy.builder().copyId(5L).sourceDeviceId(7L).targetDeviceId(8L).pin("240")
                .copyAdmin(copyAdmin).createdBy("admin").createdAt(created).build();
        when(copyJobs.findByTargetDeviceIdAndStatusOrderByCopyIdAsc(8L, DevicePersonCopy.WAITING)).thenReturn(List.of(j));
        when(copyJobs.findById(5L)).thenReturn(Optional.of(j));
        return j;
    }

    @Test
    @DisplayName("a copy waits while the source machine is still sending, then sends the person and every finger")
    void releaseCopies() {
        DevicePersonCopy job = waitingJob(true, ZonedDateTime.now().minusMinutes(3));
        AttendanceDevice target = devices.findById(8L).orElseThrow();
        onSource(DeviceUser.builder().deviceId(7L).pin("240").name("RAVI").privilege(14).build());
        DeviceCommand stillReading = DeviceCommand.builder().commandType(DeviceCommand.QUERY_FINGERPRINTS)
                .payload("240|7").status(DeviceCommand.SENT).build();
        when(commands.findByDeviceDeviceIdAndStatusIn(eq(7L), anyCollection())).thenReturn(List.of(stillReading));
        service.releaseCopies(target);
        assertTrue(queued.isEmpty());
        assertEquals(DevicePersonCopy.WAITING, job.getStatus());

        // Answered 5 seconds ago: give late uploads a moment.
        when(commands.findByDeviceDeviceIdAndStatusIn(eq(7L), anyCollection())).thenReturn(List.of());
        DeviceCommand answered = DeviceCommand.builder().commandType(DeviceCommand.QUERY_FINGERPRINTS)
                .payload("240|9").completedAt(ZonedDateTime.now().minusSeconds(5)).build();
        when(commands.findFirstByDeviceDeviceIdAndCommandTypeAndPayloadStartingWithAndCompletedAtNotNullOrderByCompletedAtDesc(
                7L, DeviceCommand.QUERY_FINGERPRINTS, "240|")).thenReturn(Optional.of(answered));
        service.releaseCopies(target);
        assertTrue(queued.isEmpty());

        answered.setCompletedAt(ZonedDateTime.now().minusSeconds(MachineUserService.SETTLE_SECONDS + 5));
        when(prints.findByDeviceIdAndPinInOrderByPinAscFingerIndexAsc(eq(7L), anyCollection())).thenReturn(List.of(
                DeviceFingerprint.builder().fingerprintId(31L).deviceId(7L).pin("240").fingerIndex(0).build(),
                DeviceFingerprint.builder().fingerprintId(32L).deviceId(7L).pin("240").fingerIndex(6).build()));
        service.releaseCopies(target);
        assertEquals(3, queued.size());
        assertEquals(DeviceCommand.COPY_USER, queued.get(0).getCommandType());
        assertEquals("copy:5:240", queued.get(0).getPayload());
        assertEquals("fp:31:240:0", queued.get(1).getPayload());
        assertEquals("fp:32:240:6", queued.get(2).getPayload());
        assertTrue(queued.stream().allMatch(c -> c.getDevice().getDeviceId() == 8L && "admin".equals(c.getCreatedBy())));
        assertEquals(DevicePersonCopy.RELEASED, job.getStatus());
        assertEquals(2, job.getFingerprintsSent());
    }

    @Test
    @DisplayName("a copy is given up when the source machine has not answered for hours")
    void copyGivesUp() {
        DevicePersonCopy job = waitingJob(true, ZonedDateTime.now().minusHours(MachineUserService.GIVE_UP_HOURS + 1));
        when(commands.findByDeviceDeviceIdAndStatusIn(eq(7L), anyCollection())).thenReturn(List.of(
                DeviceCommand.builder().commandType(DeviceCommand.QUERY_USERS).status(DeviceCommand.SENT).build()));
        service.releaseCopies(devices.findById(8L).orElseThrow());
        assertEquals(DevicePersonCopy.FAILED, job.getStatus());
        assertNotNull(job.getProblem());
        assertTrue(queued.isEmpty());
    }

    @Test
    @DisplayName("the copied person keeps the source's name, card and password; admin level only when asked")
    void copiedPersonText() {
        onSource(DeviceUser.builder().deviceId(7L).pin("240").name("RAVI").privilege(14).card("123")
                .hasPassword(true).password("4321").build());
        waitingJob(true, ZonedDateTime.now());
        assertEquals("DATA UPDATE USERINFO PIN=240\tName=RAVI\tPri=14\tPasswd=4321\tCard=123",
                service.copyUserCommandText("copy:5:240"));

        waitingJob(false, ZonedDateTime.now());
        assertEquals("DATA UPDATE USERINFO PIN=240\tName=RAVI\tPri=0\tPasswd=4321\tCard=123",
                service.copyUserCommandText("copy:5:240"));
        assertThrows(IllegalArgumentException.class, () -> service.copyUserCommandText("copy:x:240"));
    }

    @Test
    @DisplayName("once the target confirms, its list shows the copied person with the same details")
    void copiedPersonConfirmed() {
        onSource(DeviceUser.builder().deviceId(7L).pin("240").name("RAVI").privilege(14).card("123")
                .hasPassword(true).password("4321").build());
        waitingJob(true, ZonedDateTime.now());
        AttendanceDevice target = devices.findById(8L).orElseThrow();
        service.onResult(target, DeviceCommand.builder().commandType(DeviceCommand.COPY_USER).payload("copy:5:240").build(), true);
        ArgumentCaptor<DeviceUser> saved = ArgumentCaptor.forClass(DeviceUser.class);
        verify(users).save(saved.capture());
        assertEquals(8L, saved.getValue().getDeviceId());
        assertEquals("RAVI", saved.getValue().getName());
        assertEquals(14, saved.getValue().getPrivilege());
        assertEquals("4321", saved.getValue().getPassword());
        assertEquals(DeviceUser.SENT, saved.getValue().getSource());
        assertEquals("240", MachineUserService.pinOf(DeviceCommand.builder().commandType(DeviceCommand.COPY_USER)
                .payload("copy:5:240").build()));
    }

    // ── faces ────────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("faces a machine sends are kept, and a person they belong to is added to its list")
    void ingestFaces() {
        String tmp = java.util.Base64.getEncoder().encodeToString(new byte[600]);
        AttendanceDevice d = devices.findById(7L).orElseThrow();
        int lines = service.ingest(d, "OPERLOG", "FACE PIN=240\tFID=0\tSIZE=600\tVALID=1\tTMP=" + tmp
                + "\nFACE PIN=240\tFID=1\tSIZE=600\tVALID=1\tTMP=" + tmp);
        assertEquals(2, lines);
        ArgumentCaptor<DeviceFace> f = ArgumentCaptor.forClass(DeviceFace.class);
        verify(faces, times(2)).save(f.capture());
        assertEquals("FACE", f.getAllValues().get(0).getTemplateFormat());
        assertEquals(1, f.getAllValues().get(1).getFaceIndex());
        verify(users, atLeastOnce()).save(any(DeviceUser.class));
    }

    @Test
    @DisplayName("a machine that does not understand one way of asking for a face is asked the next way, up to three")
    void faceAskedAnotherWay() {
        AttendanceDevice d = devices.findById(7L).orElseThrow();
        service.onResult(d, DeviceCommand.builder().commandType(DeviceCommand.QUERY_FACES).payload("240|1")
                .resultCode("-1002").createdBy("admin").build(), false);
        assertEquals(1, queued.size());
        assertEquals("240|2", queued.get(0).getPayload());
        assertEquals("admin", queued.get(0).getCreatedBy());

        service.onResult(d, DeviceCommand.builder().commandType(DeviceCommand.QUERY_FACES).payload("240|3")
                .resultCode("-1002").build(), false);
        service.onResult(d, DeviceCommand.builder().commandType(DeviceCommand.QUERY_FACES).payload("240|1")
                .resultCode("-2").build(), false);
        assertEquals(1, queued.size(), "no fourth way, and a real failure is not retried");
    }

    @Test
    @DisplayName("a copy sends the person's faces too, unless the two machines use different face systems")
    void copyWithFaces() {
        DevicePersonCopy job = waitingJob(true, ZonedDateTime.now().minusMinutes(3));
        AttendanceDevice source = devices.findById(7L).orElseThrow();
        AttendanceDevice target = devices.findById(8L).orElseThrow();
        source.setFaceAlgorithm("7");
        target.setFaceAlgorithm("7");
        onSource(DeviceUser.builder().deviceId(7L).pin("240").name("RAVI").build());
        when(commands.findByDeviceDeviceIdAndStatusIn(eq(7L), anyCollection())).thenReturn(List.of());
        when(faces.findByDeviceIdAndPinOrderByTemplateFormatAscBioTypeAscFaceNoAscFaceIndexAsc(7L, "240")).thenReturn(List.of(
                DeviceFace.builder().faceId(51L).deviceId(7L).pin("240").templateFormat("FACE").faceIndex(0).build(),
                DeviceFace.builder().faceId(52L).deviceId(7L).pin("240").templateFormat("FACE").faceIndex(1).build()));
        service.releaseCopies(target);
        assertEquals(List.of("copy:5:240", "face:51:240", "face:52:240"),
                queued.stream().map(DeviceCommand::getPayload).toList());
        assertEquals(1, job.getFacesSent(), "two templates of one face");
        assertNull(job.getFacesNote());

        queued.clear();
        DevicePersonCopy other = waitingJob(true, ZonedDateTime.now().minusMinutes(3));
        target.setFaceAlgorithm("9");
        service.releaseCopies(target);
        assertEquals(List.of("copy:5:240"), queued.stream().map(DeviceCommand::getPayload).toList());
        assertEquals(0, other.getFacesSent());
        assertTrue(other.getFacesNote().contains("face system"), other.getFacesNote());
    }

    @Test
    @DisplayName("fingerprints are not copied between machines with different fingerprint systems, and the copy says why")
    void differentFingerprintSystems() {
        DevicePersonCopy job = waitingJob(true, ZonedDateTime.now().minusMinutes(3));
        AttendanceDevice source = devices.findById(7L).orElseThrow();
        AttendanceDevice target = devices.findById(8L).orElseThrow();
        source.setFingerprintAlgorithm("10");
        target.setFingerprintAlgorithm("9");
        onSource(DeviceUser.builder().deviceId(7L).pin("240").name("RAVI").build());
        when(commands.findByDeviceDeviceIdAndStatusIn(eq(7L), anyCollection())).thenReturn(List.of());
        when(prints.findByDeviceIdAndPinInOrderByPinAscFingerIndexAsc(eq(7L), anyCollection())).thenReturn(List.of(
                DeviceFingerprint.builder().fingerprintId(31L).deviceId(7L).pin("240").fingerIndex(0).build()));
        service.releaseCopies(target);
        assertEquals(List.of("copy:5:240"), queued.stream().map(DeviceCommand::getPayload).toList());
        assertEquals(0, job.getFingerprintsSent());
        assertTrue(job.getFingerprintsNote().contains("fingerprint system"), job.getFingerprintsNote());

        queued.clear();
        FingerprintCopyRequest req = FingerprintCopyRequest.builder().fromDeviceId(7L).toDeviceIds(List.of(8L))
                .empNos(List.of("240")).build();
        assertThrows(ValidationException.class, () -> service.copyFingerprints(req));
        assertTrue(queued.isEmpty());

        target.setFingerprintAlgorithm("10.0");
        assertTrue(MachineUserService.sameFingerprintSystem(source, target), "10 and 10.0 are the same");
        target.setFingerprintAlgorithm(null);
        assertTrue(MachineUserService.sameFingerprintSystem(source, target), "unknown is allowed");
    }
}

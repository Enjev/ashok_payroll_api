package com.jeevantech.payroll.service.attendance.push;

import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.entity.tams.DeviceCommand;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import com.jeevantech.payroll.repository.tams.DeviceCommandRepository;
import com.jeevantech.payroll.repository.tams.DeviceHeartbeatRepository;
import com.jeevantech.payroll.service.attendance.push.DevicePushService.Reply;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * <h1>Only an approved machine's punches are kept, and nothing a machine sends is ever lost</h1>
 *
 * <p>The rules under test: an unknown serial is recorded and turned away (and <em>not</em>
 * acknowledged, so the machine keeps its punches); approved and suspended machines have every punch
 * stored; rejected and archived ones are refused; times are converted from the machine's own zone;
 * a punch dated in the future is held for review rather than trusted.
 */
@DisplayName("Machine calls")
class DevicePushServiceTest {

    private AttendanceDeviceRepository devices;
    private DeviceCommandRepository commands;
    private DeviceHeartbeatRepository heartbeats;
    private DeviceEventLog events;
    private JdbcTemplate jdbc;
    private MachineUserService people;
    private DevicePushService service;

    private java.util.TimeZone originalZone;

    @org.junit.jupiter.api.AfterEach
    void restoreZone() {
        java.util.TimeZone.setDefault(originalZone);
    }

    @BeforeEach
    void setUp() {
        // The app runs on India time; pin it so the test does not depend on the machine it runs on.
        originalZone = java.util.TimeZone.getDefault();
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Kolkata"));
        devices = mock(AttendanceDeviceRepository.class);
        commands = mock(DeviceCommandRepository.class);
        heartbeats = mock(DeviceHeartbeatRepository.class);
        events = mock(DeviceEventLog.class);
        jdbc = mock(JdbcTemplate.class);
        people = mock(MachineUserService.class);
        service = new DevicePushService(devices, commands, heartbeats, events, jdbc, people);
        when(devices.save(any(AttendanceDevice.class))).thenAnswer(inv -> {
            AttendanceDevice d = inv.getArgument(0);
            if (d.getDeviceId() == null) {
                d.setDeviceId(99L);
            }
            return d;
        });
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
    }

    private AttendanceDevice machine(String status) {
        return AttendanceDevice.builder()
                .deviceId(7L).deviceName("Gate").esslSerial("SN100").deviceKind(AttendanceDevice.Kind.ESSL)
                .deviceType("IN_AND_OUT").status(status).deviceTimezone("Asia/Kolkata")
                .isActive(AttendanceDevice.Status.APPROVED.equals(status))
                .firstSeenAt(ZonedDateTime.now()).firstSeenIp("1.2.3.4")
                .lastSeenAt(ZonedDateTime.now()).lastSeenIp("1.2.3.4").knownIp("1.2.3.4").build();
    }

    private void existing(AttendanceDevice d) {
        when(devices.findByEsslSerialIgnoreCase("SN100")).thenReturn(List.of(d));
    }

    private static final String ONE_PUNCH = "1001\t2026-12-23 09:01:02\t0\t1\t0\n";

    // ── unknown machines ─────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("a new serial becomes a DISCOVERED machine that has not been approved")
    void discovered() {
        when(devices.findByEsslSerialIgnoreCase("SN100")).thenReturn(List.of());
        Reply r = service.handshake("SN100", "9.9.9.9", null);

        assertEquals(200, r.status());
        assertTrue(r.body().startsWith("GET OPTION FROM: SN100"));
        ArgumentCaptor<AttendanceDevice> saved = ArgumentCaptor.forClass(AttendanceDevice.class);
        verify(devices, atLeastOnce()).save(saved.capture());
        AttendanceDevice d = saved.getAllValues().get(0);
        assertEquals(AttendanceDevice.Status.DISCOVERED, d.getStatus());
        assertEquals(AttendanceDevice.Kind.ESSL, d.getDeviceKind());
        assertEquals("SN100", d.getEsslSerial());
        assertEquals("9.9.9.9", d.getFirstSeenIp());
        assertFalse(d.getIsActive());
        assertFalse(d.getPushProcessingEnabled());
        verify(events).record(any(), eq("DISCOVERED"), any());
    }

    @Test
    @DisplayName("an unapproved machine's punches are refused, not stored and not acknowledged")
    void unapprovedPunchesRefused() {
        existing(machine(AttendanceDevice.Status.DISCOVERED));
        Reply r = service.upload("SN100", "1.2.3.4", "ATTLOG", ONE_PUNCH);

        assertEquals(DevicePushService.REFUSED, r.status());
        assertNotEquals("OK", r.body());
        verify(jdbc, never()).update(startsWith("INSERT"), any(Object[].class));
    }

    @Test
    @DisplayName("a rejected or archived machine is refused everything")
    void closedMachines() {
        for (String status : List.of(AttendanceDevice.Status.REJECTED, AttendanceDevice.Status.ARCHIVED)) {
            existing(machine(status));
            assertEquals(DevicePushService.REFUSED, service.handshake("SN100", "1.2.3.4", null).status());
            assertEquals(DevicePushService.REFUSED, service.heartbeat("SN100", "1.2.3.4", null).status());
            assertEquals(DevicePushService.REFUSED, service.upload("SN100", "1.2.3.4", "ATTLOG", ONE_PUNCH).status());
        }
        verify(jdbc, never()).update(startsWith("INSERT"), any(Object[].class));
    }

    @Test
    @DisplayName("a serial that is not shaped like a serial is not given a row")
    void badSerial() {
        assertThrows(IllegalArgumentException.class, () -> service.handshake("a b;c", "1.1.1.1", null));
        assertThrows(IllegalArgumentException.class, () -> service.upload("x", "1.1.1.1", "ATTLOG", ONE_PUNCH));
        verify(devices, never()).save(any());
    }

    @Test
    @DisplayName("once fifty machines wait for approval, new serials are ignored")
    void discoveryCap() {
        when(devices.findByEsslSerialIgnoreCase("SN100")).thenReturn(List.of());
        when(devices.countRecentDiscovered(any())).thenReturn(50L);
        assertEquals(DevicePushService.REFUSED, service.handshake("SN100", "1.1.1.1", null).status());
        verify(devices, never()).save(any());
    }

    @Test
    @DisplayName("one address cannot put more than ten unapproved machines on the list")
    void discoveryCapPerAddress() {
        when(devices.findByEsslSerialIgnoreCase("SN100")).thenReturn(List.of());
        when(devices.countRecentDiscovered(any())).thenReturn(10L);
        when(devices.countRecentDiscoveredFromIp(eq("1.1.1.1"), any())).thenReturn(10L);
        assertEquals(DevicePushService.REFUSED, service.handshake("SN100", "1.1.1.1", null).status());
        verify(devices, never()).save(any());
    }

    // ── approved and suspended machines ──────────────────────────────────────────────────────

    @Test
    @DisplayName("an approved machine's punches are stored exactly as sent, and acknowledged")
    void approvedStores() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        existing(d);
        Reply r = service.upload("SN100", "1.2.3.4", "ATTLOG",
                "1001\t2026-12-23 09:01:02\t0\t1\t0\n1002\t2026-12-23 09:02:00\t1\t1\t0\n");

        assertEquals(200, r.status());
        assertEquals("OK", r.body());
        verify(jdbc, times(2)).update(startsWith("INSERT INTO device_punch_inbox"), any(Object[].class));
        assertEquals(LocalDateTime.of(2026, 12, 23, 9, 2, 0), d.getLastPunchAt());
        verify(events).record(eq(d), eq("PUNCH_BATCH"), any());
    }

    @Test
    @DisplayName("every unreadable line is kept, not just a few samples")
    void unreadableLinesKept() {
        existing(machine(AttendanceDevice.Status.APPROVED));
        Reply r = service.upload("SN100", "1.2.3.4", "ATTLOG",
                "garbage one\nnot a punch\n1001\t2026-12-23 09:01:02\t0\t1\t0\nfour\nfive\n");
        assertEquals("OK", r.body());
        verify(jdbc, times(4)).update(startsWith("INSERT INTO device_rejected_line"), any(Object[].class));
        verify(jdbc, times(1)).update(startsWith("INSERT INTO device_punch_inbox"), any(Object[].class));
    }

    @Test
    @DisplayName("a punch older than the machine's count-from date is stored as skipped")
    void beforeCountFromIsSkipped() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        d.setPushCountFrom(LocalDateTime.of(2026, 12, 24, 0, 0).toLocalDate());
        existing(d);
        service.upload("SN100", "1.2.3.4", "ATTLOG", "1001\t2026-12-23 09:01:02\t0\t1\t0\n");
        var status = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(startsWith("INSERT INTO device_punch_inbox"), status.capture());
        assertTrue(java.util.Arrays.asList(status.getValue()).contains("SKIPPED"));
    }

    @Test
    @DisplayName("a suspended machine's punches are still stored, to be processed on resume")
    void suspendedStores() {
        existing(machine(AttendanceDevice.Status.SUSPENDED));
        Reply r = service.upload("SN100", "1.2.3.4", "ATTLOG", ONE_PUNCH);
        assertEquals("OK", r.body());
        verify(jdbc).update(startsWith("INSERT INTO device_punch_inbox"), any(Object[].class));
    }

    @Test
    @DisplayName("a resent punch is acknowledged but changes nothing")
    void duplicateIgnored() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        existing(d);
        when(jdbc.update(startsWith("INSERT"), any(Object[].class))).thenReturn(0);
        Reply r = service.upload("SN100", "1.2.3.4", "ATTLOG", ONE_PUNCH);
        assertEquals("OK", r.body());
        assertNull(d.getLastPunchAt());
    }

    @Test
    @DisplayName("the machine's own time zone is converted to the server's")
    void timeZoneConversion() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        d.setDeviceTimezone("UTC");
        existing(d);
        service.upload("SN100", "1.2.3.4", "ATTLOG", "1001\t2026-12-23 04:00:00\t0\t1\t0\n");

        ArgumentCaptor<Object> args = ArgumentCaptor.forClass(Object.class);
        verify(jdbc).update(startsWith("INSERT"), args.capture(), args.capture(), args.capture(), args.capture(),
                args.capture(), args.capture(), args.capture(), args.capture(), args.capture(), args.capture(),
                args.capture());
        List<Object> v = args.getAllValues();
        assertEquals(LocalDateTime.of(2026, 12, 23, 4, 0, 0), v.get(2), "device time kept as sent");
        LocalDateTime expected = LocalDateTime.of(2026, 12, 23, 4, 0, 0).atZone(java.time.ZoneId.of("UTC"))
                .withZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalDateTime();
        assertEquals(expected, v.get(3), "punch time in the server's zone");
    }

    @Test
    @DisplayName("a single punch half an hour old from a machine that stayed in contact is held: the clock may be slow")
    void slowClockHeld() {
        existing(machine(AttendanceDevice.Status.APPROVED));
        inContactAt(29, 24, 19, 14, 9, 4);
        String t = LocalDateTime.now().minusMinutes(30).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        service.upload("SN100", "1.2.3.4", "ATTLOG", "1001\t" + t + "\t0\t1\t0\n");
        var args = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(startsWith("INSERT INTO device_punch_inbox"), args.capture());
        var list = java.util.Arrays.asList(args.getValue());
        assertTrue(list.contains("REVIEW"));
        assertTrue(list.stream().anyMatch(o -> o instanceof String m && m.contains("clock may be slow")));
    }

    @Test
    @DisplayName("a punch a few minutes old, and a batch of older punches, are not held for the clock")
    void normalDelayNotHeld() {
        existing(machine(AttendanceDevice.Status.APPROVED));
        java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        String recent = LocalDateTime.now().minusMinutes(2).format(f);
        String older1 = LocalDateTime.now().minusHours(3).format(f);
        String older2 = LocalDateTime.now().minusHours(2).format(f);
        service.upload("SN100", "1.2.3.4", "ATTLOG", "1001\t" + recent + "\t0\t1\t0\n");
        service.upload("SN100", "1.2.3.4", "ATTLOG", "1002\t" + older1 + "\t0\t1\t0\n1003\t" + older2 + "\t0\t1\t0\n");
        var args = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbc, times(3)).update(startsWith("INSERT INTO device_punch_inbox"), args.capture());
        args.getAllValues().forEach(a -> assertTrue(java.util.Arrays.asList(a).contains("PENDING")));
    }

    @Test
    @DisplayName("a punch dated in the future is stored but held for review")
    void futurePunch() {
        existing(machine(AttendanceDevice.Status.APPROVED));
        String future = LocalDateTime.now().plusDays(2).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        service.upload("SN100", "1.2.3.4", "ATTLOG", "1001\t" + future + "\t0\t1\t0\n");

        ArgumentCaptor<Object> args = ArgumentCaptor.forClass(Object.class);
        verify(jdbc).update(startsWith("INSERT"), args.capture(), args.capture(), args.capture(), args.capture(),
                args.capture(), args.capture(), args.capture(), args.capture(), args.capture(), args.capture(),
                args.capture());
        assertEquals("REVIEW", args.getAllValues().get(9));
    }

    @Test
    @DisplayName("unreadable lines are reported in the event log and do not block the rest")
    void unreadableLines() {
        existing(machine(AttendanceDevice.Status.APPROVED));
        Reply r = service.upload("SN100", "1.2.3.4", "ATTLOG", "junk line\n" + ONE_PUNCH);
        assertEquals("OK", r.body());
        verify(jdbc, times(1)).update(startsWith("INSERT INTO device_punch_inbox"), any(Object[].class));
        verify(jdbc, times(1)).update(startsWith("INSERT INTO device_rejected_line"), any(Object[].class));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(events).record(any(), eq("PUNCH_BATCH"), data.capture());
        assertEquals(1, data.getValue().get("unreadable"));
    }

    @Test
    @DisplayName("other tables (users, operation log) are acknowledged and ignored")
    void otherTables() {
        existing(machine(AttendanceDevice.Status.APPROVED));
        assertEquals("OK", service.upload("SN100", "1.2.3.4", "OPERLOG", "OPLOG 4\t0\n").body());
        verify(jdbc, never()).update(startsWith("INSERT"), any(Object[].class));
    }

    // ── contact bookkeeping ──────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("a pre-registered machine's first call records where it is, and that becomes its normal address")
    void firstContactOfPreRegistered() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        d.setFirstSeenAt(null);
        d.setLastSeenAt(null);
        d.setLastSeenIp(null);
        d.setKnownIp(null);
        existing(d);
        service.heartbeat("SN100", "5.5.5.5", null);
        assertNotNull(d.getFirstSeenAt());
        assertEquals("5.5.5.5", d.getKnownIp());
        assertEquals("5.5.5.5", d.getLastSeenIp());
        verify(events).record(eq(d), eq("FIRST_CONTACT"), any());
    }

    @Test
    @DisplayName("calling from a different address than the approved one raises an alert event, and carries on")
    void ipChanged() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        existing(d);
        Reply r = service.heartbeat("SN100", "8.8.8.8", null);
        assertEquals(200, r.status(), "an address change never blocks a machine");
        assertEquals("8.8.8.8", d.getLastSeenIp());
        assertEquals("1.2.3.4", d.getKnownIp(), "the approved address is kept until someone accepts the new one");
        verify(events).record(eq(d), eq("IP_CHANGED"), any());
    }

    @Test
    @DisplayName("punches from an address other than the approved one are stored for review, not counted")
    void punchFromUnknownAddressHeld() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        existing(d);
        Reply r = service.upload("SN100", "8.8.8.8", "ATTLOG", ONE_PUNCH);
        assertEquals("OK", r.body(), "still acknowledged, so the machine does not resend forever");
        var args = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(startsWith("INSERT INTO device_punch_inbox"), args.capture());
        var list = java.util.Arrays.asList(args.getValue());
        assertTrue(list.contains("REVIEW"));
        assertTrue(list.stream().anyMatch(o -> o instanceof String s && s.startsWith("Sent from an unrecognised address")));
    }

    @Test
    @DisplayName("a machine that was flagged offline is marked online again on its next call")
    void cameBack() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        d.setOfflineAlerted(true);
        existing(d);
        service.heartbeat("SN100", "1.2.3.4", null);
        assertFalse(d.getOfflineAlerted());
        verify(events).record(d, "CAME_ONLINE");
    }

    @Test
    @DisplayName("what the machine reports about itself is kept")
    void infoApplied() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        existing(d);
        service.heartbeat("SN100", "1.2.3.4", "Ver 6.60,12,3,456,192.168.1.5");
        assertEquals("Ver 6.60", d.getFirmware());
        assertEquals(12, d.getUserCount());
        assertEquals(456, d.getLogCount());
    }

    // ── commands ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("with nothing queued the heartbeat answers OK")
    void noCommands() {
        existing(machine(AttendanceDevice.Status.APPROVED));
        when(commands.findByDeviceDeviceIdAndStatusOrderByCommandIdAsc(eq(7L), eq("QUEUED"), any(Pageable.class)))
                .thenReturn(List.of());
        assertEquals("OK", service.heartbeat("SN100", "1.2.3.4", null).body());
    }

    @Test
    @DisplayName("queued commands are handed over once and marked sent")
    void commandsDelivered() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        existing(d);
        DeviceCommand reboot = DeviceCommand.builder().commandId(11L).device(d).commandType("REBOOT").build();
        DeviceCommand sync = DeviceCommand.builder().commandId(12L).device(d).commandType("SYNC_LOGS")
                .payload("2026-12-20 00:00:00|2026-12-23 00:00:00").build();
        when(commands.findByDeviceDeviceIdAndStatusOrderByCommandIdAsc(eq(7L), eq("QUEUED"), any(Pageable.class)))
                .thenReturn(List.of(reboot, sync));

        Reply r = service.heartbeat("SN100", "1.2.3.4", null);

        assertTrue(r.body().contains("C:11:REBOOT\n"));
        assertTrue(r.body().contains("C:12:DATA QUERY ATTLOG StartTime=2026-12-20 00:00:00\tEndTime=2026-12-23 00:00:00\n"));
        assertEquals(DeviceCommand.SENT, reboot.getStatus());
        assertNotNull(reboot.getSentAt());
        assertEquals(DeviceCommand.SENT, sync.getStatus());
    }

    @Test
    @DisplayName("a command that cannot be formatted fails on its own and does not break the heartbeat")
    void badCommand() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        existing(d);
        DeviceCommand bad = DeviceCommand.builder().commandId(13L).device(d).commandType("SYNC_LOGS").payload("garbage").build();
        when(commands.findByDeviceDeviceIdAndStatusOrderByCommandIdAsc(eq(7L), eq("QUEUED"), any(Pageable.class)))
                .thenReturn(List.of(bad));
        Reply r = service.heartbeat("SN100", "1.2.3.4", null);
        assertEquals(200, r.status());
        assertEquals("OK", r.body());
        assertEquals(DeviceCommand.FAILED, bad.getStatus());
    }

    @Test
    @DisplayName("a machine waiting for approval is given no commands")
    void noCommandsBeforeApproval() {
        existing(machine(AttendanceDevice.Status.DISCOVERED));
        assertEquals("OK", service.heartbeat("SN100", "1.2.3.4", null).body());
        verifyNoInteractions(commands);
    }

    @Test
    @DisplayName("a command result closes the command, but only for the machine it was sent to")
    void commandResult() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        existing(d);
        AttendanceDevice other = machine(AttendanceDevice.Status.APPROVED);
        other.setDeviceId(8L);
        DeviceCommand mine = DeviceCommand.builder().commandId(21L).device(d).commandType("REBOOT").status("SENT").build();
        DeviceCommand notMine = DeviceCommand.builder().commandId(22L).device(other).commandType("REBOOT").status("SENT").build();
        when(commands.findById(21L)).thenReturn(java.util.Optional.of(mine));
        when(commands.findById(22L)).thenReturn(java.util.Optional.of(notMine));

        service.commandResult("SN100", "1.2.3.4", "ID=21&Return=0&CMD=REBOOT\nID=22&Return=0&CMD=REBOOT\n");

        assertEquals(DeviceCommand.DONE, mine.getStatus());
        assertEquals("SENT", notMine.getStatus());
    }

    @Test
    @DisplayName("a negative return code marks the command failed")
    void commandFailed() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        existing(d);
        DeviceCommand c = DeviceCommand.builder().commandId(31L).device(d).commandType("SYNC_LOGS").status("SENT").build();
        when(commands.findById(31L)).thenReturn(java.util.Optional.of(c));
        service.commandResult("SN100", "1.2.3.4", "ID=31&Return=-1002&CMD=DATA");
        assertEquals(DeviceCommand.FAILED, c.getStatus());
        assertEquals("-1002", c.getResultCode());
    }

    @Test
    @DisplayName("people uploaded by an approved machine are stored; an unapproved machine's are not")
    void peopleUploads() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        existing(d);
        assertEquals("OK", service.upload("SN100", "1.2.3.4", "OPERLOG", "USER PIN=5\tName=A").body());
        verify(people).ingest(d, "OPERLOG", "USER PIN=5\tName=A");

        AttendanceDevice waiting = machine(AttendanceDevice.Status.DISCOVERED);
        existing(waiting);
        service.upload("SN100", "1.2.3.4", "USERINFO", "PIN=5");
        verify(people, never()).ingest(eq(waiting), anyString(), anyString());
    }

    @Test
    @DisplayName("newer firmware's query answer is stored and acknowledged with the table and count")
    void queryData() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        existing(d);
        when(people.ingest(d, "user", "user pin=1\tname=A\nuser pin=2\tname=B")).thenReturn(2);
        Reply r = service.queryData("SN100", "1.2.3.4", "user", "user pin=1\tname=A\nuser pin=2\tname=B");
        assertEquals(200, r.status());
        assertEquals("user=2", r.body());
        assertEquals("data=0", service.queryData("SN100", "1.2.3.4", "x;y", "").body());
    }

    @Test
    @DisplayName("a fingerprint command is built from the stored template when it is sent")
    void fingerprintCommandSent() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        existing(d);
        DeviceCommand c = DeviceCommand.builder().commandId(41L).device(d)
                .commandType(DeviceCommand.PUT_FINGERPRINT).payload("fp:9:11506:3").status("QUEUED").build();
        when(commands.findByDeviceDeviceIdAndStatusOrderByCommandIdAsc(eq(7L), eq("QUEUED"), any(Pageable.class)))
                .thenReturn(List.of(c));
        when(people.fingerprintCommandText("fp:9:11506:3")).thenReturn("DATA UPDATE FINGERTMP PIN=11506\tFID=3");
        String body = service.heartbeat("SN100", "1.2.3.4", null).body();
        assertEquals("C:41:DATA UPDATE FINGERTMP PIN=11506\tFID=3\n", body);
        assertEquals(DeviceCommand.SENT, c.getStatus());
    }

    @Test
    @DisplayName("copies waiting for the machine are released first, and a copied person is built when sent")
    void copiedPersonSent() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        existing(d);
        DeviceCommand c = DeviceCommand.builder().commandId(42L).device(d)
                .commandType(DeviceCommand.COPY_USER).payload("copy:5:240").status("QUEUED").build();
        when(commands.findByDeviceDeviceIdAndStatusOrderByCommandIdAsc(eq(7L), eq("QUEUED"), any(Pageable.class)))
                .thenReturn(List.of(c));
        when(people.copyUserCommandText("copy:5:240")).thenReturn("DATA UPDATE USERINFO PIN=240\tName=A\tPri=0");
        String body = service.heartbeat("SN100", "1.2.3.4", null).body();
        assertEquals("C:42:DATA UPDATE USERINFO PIN=240\tName=A\tPri=0\n", body);
        org.mockito.InOrder order = inOrder(people, commands);
        order.verify(people).releaseCopies(d);
        order.verify(commands).findByDeviceDeviceIdAndStatusOrderByCommandIdAsc(eq(7L), eq("QUEUED"), any(Pageable.class));
    }

    @Test
    @DisplayName("a command result is passed on, so the people list follows what the machine did")
    void resultPassedOn() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        existing(d);
        DeviceCommand c = DeviceCommand.builder().commandId(51L).device(d).commandType(DeviceCommand.DELETE_USER)
                .payload("240").status("SENT").build();
        when(commands.findById(51L)).thenReturn(java.util.Optional.of(c));
        service.commandResult("SN100", "1.2.3.4", "ID=51&Return=0&CMD=DATA");
        verify(people).onResult(d, c, true);
    }

    /** Heartbeat rows left this many minutes ago. */
    private void inContactAt(int... minutesAgo) {
        List<com.jeevantech.payroll.entity.tams.DeviceHeartbeat> rows = java.util.Arrays.stream(minutesAgo)
                .mapToObj(m -> com.jeevantech.payroll.entity.tams.DeviceHeartbeat.builder().deviceId(7L)
                        .receivedAt(ZonedDateTime.now().minusMinutes(m)).build()).toList();
        when(heartbeats.findSince(eq(7L), any())).thenReturn(rows);
    }

    @Test
    @DisplayName("a late punch from a machine that was out of contact is counted, even if it called before sending it")
    void lateAfterOutageNotHeld() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        existing(d);
        inContactAt(29, 0);
        String t = LocalDateTime.now().minusMinutes(30).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        service.upload("SN100", "1.2.3.4", "ATTLOG", "1001\t" + t + "\t0\t1\t0\n");
        var args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).update(startsWith("INSERT INTO device_punch_inbox"), args.capture());
        assertTrue(java.util.Arrays.asList(args.getValue()).contains("PENDING"));
        assertNull(d.getClockDriftSeconds(), "lateness from an outage is not clock drift");
    }

    @Test
    @DisplayName("a caller with the right serial at another address gets no commands and cannot change anything")
    void foreignAddressGetsNothing() {
        AttendanceDevice d = machine(AttendanceDevice.Status.APPROVED);
        d.setModel("X2008");
        existing(d);

        assertEquals("OK", service.heartbeat("SN100", "6.6.6.6", "Ver 9,1,1,1").body());
        assertEquals("OK", service.upload("SN100", "6.6.6.6", "USERINFO", "PIN=5\tPri=14").body());
        assertEquals("user=0", service.queryData("SN100", "6.6.6.6", "user", "user pin=5\tprivilege=14").body());
        assertEquals("OK", service.commandResult("SN100", "6.6.6.6", "ID=5&Return=0&CMD=DATA\nPIN=5").body());
        service.handshake("SN100", "6.6.6.6", "FAKE");

        verifyNoInteractions(people, commands);
        assertNull(d.getFirmware());
        assertEquals("X2008", d.getModel());
        assertEquals("1.2.3.4", d.getKnownIp());
    }
}

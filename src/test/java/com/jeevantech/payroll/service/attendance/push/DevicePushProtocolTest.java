package com.jeevantech.payroll.service.attendance.push;

import com.jeevantech.payroll.service.attendance.push.DevicePushProtocol.AttlogParse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Push protocol: reading what a machine sends, and answering it")
class DevicePushProtocolTest {

    @Test
    @DisplayName("TimeZone is sent only when set, and only as a plain number")
    void timeZoneLine() {
        assertFalse(DevicePushProtocol.handshakeResponse("SN1", 10).contains("TimeZone"));
        assertFalse(DevicePushProtocol.handshakeResponse("SN1", 10, "").contains("TimeZone"));
        assertTrue(DevicePushProtocol.handshakeResponse("SN1", 10, "330").contains("\nTimeZone=330\n"));
        assertTrue(DevicePushProtocol.handshakeResponse("SN1", 10, " 5.5 ").contains("\nTimeZone=5.5\n"));
        assertTrue(DevicePushProtocol.pushConfigResponse(10, "+5.5").contains("\nTimeZone=+5.5\n"));
        assertFalse(DevicePushProtocol.handshakeResponse("SN1", 10, "5\nRealtime=0").contains("TimeZone"));
        assertFalse(DevicePushProtocol.handshakeResponse("SN1", 10, "Asia/Kolkata").contains("TimeZone"));
        assertTrue(DevicePushProtocol.handshakeResponse("SN1", 10, "330").startsWith("GET OPTION FROM: SN1\n"));
    }

    @Test
    @DisplayName("tab separated punch lines are read with their codes")
    void tabSeparated() {
        AttlogParse p = DevicePushProtocol.parseAttlog(
                "1001\t2026-12-23 09:01:02\t0\t1\t0\t0\t0\n1002\t2026-12-23 17:30:00\t1\t15\t0\n");
        assertEquals(2, p.lines().size());
        assertEquals(0, p.rejected());
        var first = p.lines().get(0);
        assertEquals("1001", first.pin());
        assertEquals(LocalDateTime.of(2026, 12, 23, 9, 1, 2), first.deviceTime());
        assertEquals("0", first.status());
        assertEquals("1", first.verify());
        assertEquals("1", p.lines().get(1).status());
    }

    @Test
    @DisplayName("space separated lines (some firmware) are read too")
    void spaceSeparated() {
        AttlogParse p = DevicePushProtocol.parseAttlog("1001 2026-12-23 09:01:02 0 1 0");
        assertEquals(1, p.lines().size());
        assertEquals("1001", p.lines().get(0).pin());
        assertEquals(LocalDateTime.of(2026, 12, 23, 9, 1, 2), p.lines().get(0).deviceTime());
    }

    @Test
    @DisplayName("windows line endings and blank lines are ignored")
    void lineEndings() {
        AttlogParse p = DevicePushProtocol.parseAttlog("\r\n1\t2026-12-23 09:01:02\t0\r\n\r\n2\t2026-12-23 09:02:02\t0\r\n");
        assertEquals(2, p.lines().size());
    }

    @Test
    @DisplayName("an unreadable line is counted and sampled, and does not stop the others")
    void badLines() {
        AttlogParse p = DevicePushProtocol.parseAttlog(
                "garbage\n1001\t2026-13-45 99:99:99\t0\n1001\t2026-12-23 09:01:02\t0\n");
        assertEquals(1, p.lines().size());
        assertEquals(2, p.rejected());
        assertFalse(p.rejectedSamples().isEmpty());
    }

    @Test
    @DisplayName("a pin with odd characters is refused")
    void oddPin() {
        assertEquals(1, DevicePushProtocol.parseAttlog("1001; DROP\t2026-12-23 09:01:02\t0").rejected());
    }

    @Test
    @DisplayName("empty or missing bodies give nothing")
    void empty() {
        assertTrue(DevicePushProtocol.parseAttlog(null).lines().isEmpty());
        assertTrue(DevicePushProtocol.parseAttlog("  \n ").lines().isEmpty());
    }

    @Test
    @DisplayName("status codes map to IN or OUT; unknown means IN")
    void directions() {
        assertEquals("IN", DevicePushProtocol.directionOf("0"));
        assertEquals("OUT", DevicePushProtocol.directionOf("1"));
        assertEquals("OUT", DevicePushProtocol.directionOf("2"));
        assertEquals("IN", DevicePushProtocol.directionOf("3"));
        assertEquals("IN", DevicePushProtocol.directionOf("4"));
        assertEquals("OUT", DevicePushProtocol.directionOf("5"));
        assertEquals("IN", DevicePushProtocol.directionOf("255"));
        assertEquals("IN", DevicePushProtocol.directionOf(null));
    }

    @Test
    @DisplayName("serial numbers must look like serial numbers")
    void serials() {
        assertTrue(DevicePushProtocol.isValidSerial("PGG2242200842"));
        assertTrue(DevicePushProtocol.isValidSerial("abc-123_x"));
        assertFalse(DevicePushProtocol.isValidSerial(null));
        assertFalse(DevicePushProtocol.isValidSerial("ab"));
        assertFalse(DevicePushProtocol.isValidSerial("has space"));
        assertFalse(DevicePushProtocol.isValidSerial("a;b'c"));
        assertFalse(DevicePushProtocol.isValidSerial("x".repeat(65)));
    }

    @Test
    @DisplayName("the handshake names the machine, asks for live pushes and sets no time zone")
    void handshake() {
        String r = DevicePushProtocol.handshakeResponse("SN123", 10);
        assertTrue(r.startsWith("GET OPTION FROM: SN123\n"));
        assertTrue(r.contains("Delay=10\n"));
        assertTrue(r.contains("Realtime=1\n"));
        assertFalse(r.contains("TimeZone"), "we do not change the machine's own clock setting");
    }

    @Test
    @DisplayName("the INFO parameter is read leniently")
    void info() {
        var i = DevicePushProtocol.parseInfo("Ver 6.60 Jun 30 2020,12,3,456,192.168.1.5");
        assertEquals("Ver 6.60 Jun 30 2020", i.firmware());
        assertEquals(12, i.userCount());
        assertEquals(456, i.logCount());
        var none = DevicePushProtocol.parseInfo(null);
        assertNull(none.firmware());
        var odd = DevicePushProtocol.parseInfo("V1,abc,,x");
        assertEquals("V1", odd.firmware());
        assertNull(odd.userCount());
        assertNull(odd.logCount());
        assertNull(i.faceAlgorithm());
        assertNull(i.faceCount());

        var face = DevicePushProtocol.parseInfo("Ver 8.0.4.2-20180309,25,30,1500,192.168.1.10,10,7,12,20,111");
        assertEquals(30, face.fingerprintCount());
        assertEquals(20, face.faceCount());
        assertEquals("10", face.fingerprintAlgorithm());
        assertEquals("7", face.faceAlgorithm());
        var noFace = DevicePushProtocol.parseInfo("Ver 6.60,25,30,1500,192.168.1.10,10,0,0,0");
        assertEquals("10", noFace.fingerprintAlgorithm());
        assertNull(noFace.faceAlgorithm(), "0 means no face system");
    }

    @Test
    @DisplayName("faces are read as the machine sent them, and written back the same way")
    void faces() {
        String tmp = java.util.Base64.getEncoder().encodeToString(new byte[1200]);
        var r = DevicePushProtocol.parseUserData(String.join("\n",
                "FACE PIN=240\tFID=0\tSIZE=1200\tVALID=1\tTMP=" + tmp,
                "FACE PIN=240\tFID=11\tSIZE=1200\tVALID=1\tTMP=" + tmp,
                "BIODATA Pin=241\tNo=0\tIndex=0\tValid=1\tDuress=0\tType=9\tMajorVer=39\tMinorVer=1\tFormat=0\tTmp=" + tmp,
                "BIODATA Pin=242\tNo=0\tIndex=0\tValid=1\tDuress=0\tType=8\tMajorVer=1\tTmp=" + tmp));
        assertEquals(3, r.faces().size());
        assertEquals(1, r.otherLines(), "a palm (type 8) is not a face");
        assertEquals("FACE", r.faces().get(0).format());
        assertEquals(11, r.faces().get(1).index());
        assertEquals(9, r.faces().get(2).bioType());
        assertEquals("39", r.faces().get(2).majorVer());
        assertTrue(r.fingerprints().isEmpty());

        assertEquals("DATA UPDATE FACE PIN=240\tFID=11\tSIZE=1200\tVALID=1\tTMP=" + tmp,
                DevicePushProtocol.faceText("240", "FACE", 0, 0, 11, tmp, 1200, 1, null, null));
        assertEquals("DATA UPDATE BIODATA Pin=241\tNo=0\tIndex=0\tValid=1\tDuress=0\tType=9\tMajorVer=39\tMinorVer=1\tFormat=0\tTmp=" + tmp,
                DevicePushProtocol.faceText("241", "BIODATA", 9, 0, 0, tmp, null, 1, "39", "1"));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.faceText("241", "BIODATA", 1, 0, 0, tmp, null, 1, null, null));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.faceText("241", "FACE", 0, 0, 0, "bad\ttemplate", null, 1, null, null));
    }

    @Test
    @DisplayName("a face is asked for in three ways, one at a time")
    void faceQueries() {
        assertEquals("C:1:DATA QUERY FACE PIN=240", DevicePushProtocol.formatCommand(1, "QUERY_FACES", "240|1"));
        assertEquals("C:2:DATA QUERY BIODATA Type=2\tPIN=240", DevicePushProtocol.formatCommand(2, "QUERY_FACES", "240|2"));
        assertEquals("C:3:DATA QUERY BIODATA Type=9\tPIN=240", DevicePushProtocol.formatCommand(3, "QUERY_FACES", "240|3"));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.formatCommand(4, "QUERY_FACES", "240|4"));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.formatCommand(4, "QUERY_FACES", "240"));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.formatCommand(4, "PUT_FACE", "face:1:240"));
    }

    @Test
    @DisplayName("commands are formatted for the machine, and only the allowed ones")
    void commands() {
        assertEquals("C:7:REBOOT", DevicePushProtocol.formatCommand(7, "REBOOT", null));
        assertEquals("C:8:INFO", DevicePushProtocol.formatCommand(8, "INFO", null));
        assertEquals("C:9:DATA QUERY ATTLOG StartTime=2026-12-20 00:00:00\tEndTime=2026-12-23 00:00:00",
                DevicePushProtocol.formatCommand(9, "SYNC_LOGS", "2026-12-20 00:00:00|2026-12-23 00:00:00"));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.formatCommand(1, "SYNC_LOGS", "bad"));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.formatCommand(1, "SYNC_LOGS", null));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.formatCommand(1, "FORMAT", null));
        assertThrows(IllegalArgumentException.class,
                () -> DevicePushProtocol.formatCommand(1, "SYNC_LOGS", "2026-12-20 00:00:00|x; rm"));
    }

    @Test
    @DisplayName("command results are read, and noise is skipped")
    void commandResults() {
        var r = DevicePushProtocol.parseCommandResults("ID=12&Return=0&CMD=DATA\nID=13&Return=-1002&CMD=REBOOT\nnot a result\n");
        assertEquals(2, r.size());
        assertEquals(12, r.get(0).commandId());
        assertEquals(0, r.get(0).returnCode());
        assertEquals(-1002, r.get(1).returnCode());
        assertEquals("REBOOT", r.get(1).command());
    }

    @Test
    @DisplayName("an hour without a leading zero is read, not rejected")
    void hourWithoutLeadingZero() {
        AttlogParse r = DevicePushProtocol.parseAttlog("101\t2026-12-23 9:01:00\t0\t1\t0\n102 2026-12-23 9:02:03 0 1 0");
        assertEquals(0, r.rejected());
        assertEquals(2, r.lines().size());
        assertEquals(LocalDateTime.of(2026, 12, 23, 9, 1, 0), r.lines().get(0).deviceTime());
        assertEquals(LocalDateTime.of(2026, 12, 23, 9, 2, 3), r.lines().get(1).deviceTime());
    }

    @Test
    @DisplayName("people commands are formatted for the machine")
    void peopleCommands() {
        assertEquals("C:1:DATA QUERY USERINFO", DevicePushProtocol.formatCommand(1, "QUERY_USERS", null));
        assertEquals("C:2:DATA QUERY FINGERTMP PIN=11506", DevicePushProtocol.formatCommand(2, "QUERY_FINGERPRINTS", "11506"));
        assertEquals("C:3:DATA DELETE USERINFO PIN=240", DevicePushProtocol.formatCommand(3, "DELETE_USER", "240"));
        assertEquals("C:4:DATA UPDATE USERINFO PIN=240\tName=RAVI KUMAR\tPri=0",
                DevicePushProtocol.formatCommand(4, "SET_USER", DevicePushProtocol.setUserPayload("240", "RAVI KUMAR", 0, null)));
        assertEquals("C:5:DATA UPDATE USERINFO PIN=240\tName=A B\tPri=14\tCard=12345678",
                DevicePushProtocol.formatCommand(5, "SET_USER", DevicePushProtocol.setUserPayload("240", "A\tB", 14, "12345678")));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.formatCommand(6, "DELETE_USER", "1\nREBOOT"));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.formatCommand(6, "QUERY_FINGERPRINTS", null));
        assertEquals("C:7:DATA QUERY FINGERTMP PIN=240\tFingerID=0",
                DevicePushProtocol.formatCommand(7, "QUERY_FINGERPRINTS", DevicePushProtocol.fingerprintQueryPayload("240", 0)));
        assertEquals("C:8:DATA QUERY FINGERTMP PIN=240\tFingerID=9",
                DevicePushProtocol.formatCommand(8, "QUERY_FINGERPRINTS", "240|9"));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.formatCommand(6, "QUERY_FINGERPRINTS", "240|10"));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.formatCommand(6, "QUERY_FINGERPRINTS", "240|x"));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.formatCommand(6, "QUERY_FINGERPRINTS", "240|1|2"));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.fingerprintQueryPayload("240", -1));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.formatCommand(6, "SET_USER", "1|x"));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.formatCommand(6, "SET_USER", "1|x|99|"));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.formatCommand(6, "PUT_FINGERPRINT", "fp:1:2:3"));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.formatResolved(6, "A\nB"));
    }

    @Test
    @DisplayName("names are cut to what a machine holds, and cannot break the command line")
    void machineNames() {
        assertEquals("ABCDEFGHIJKLMNOPQRSTUVWX", DevicePushProtocol.machineName("ABCDEFGHIJKLMNOPQRSTUVWXYZ"));
        assertEquals("A B C", DevicePushProtocol.machineName(" A\t B|C\r\n"));
        assertEquals("A B", DevicePushProtocol.machineName("A=B"));
        assertEquals("", DevicePushProtocol.machineName(null));
        assertEquals("1|x|0|", DevicePushProtocol.setUserPayload("1", "x", -3, "12ab"));
    }

    @Test
    @DisplayName("a fingerprint is written back in the dialect it was read in, with its real size")
    void fingerprintWrite() {
        String tmp = java.util.Base64.getEncoder().encodeToString(new byte[600]);
        assertEquals("DATA UPDATE FINGERTMP PIN=240\tFID=6\tSize=600\tValid=1\tTMP=" + tmp,
                DevicePushProtocol.fingerprintText("240", 6, tmp, 0, null, "FP", null, null));
        assertEquals("DATA UPDATE BIODATA Pin=240\tNo=2\tIndex=0\tValid=1\tDuress=0\tType=1\tMajorVer=12\tMinorVer=0"
                        + "\tFormat=0\tTmp=" + tmp,
                DevicePushProtocol.fingerprintText("240", 2, tmp, null, 1, "BIODATA", "12", null));
        assertThrows(IllegalArgumentException.class,
                () -> DevicePushProtocol.fingerprintText("240", 10, tmp, null, 1, "FP", null, null));
        assertThrows(IllegalArgumentException.class,
                () -> DevicePushProtocol.fingerprintText("240", 1, "abc\tdef", null, 1, "FP", null, null));
    }

    @Test
    @DisplayName("people and fingerprints are read in every dialect machines use")
    void parsePeople() {
        byte[] raw = new byte[40];
        java.util.Arrays.fill(raw, (byte) 0xFB);
        String tmp = java.util.Base64.getEncoder().encodeToString(raw);
        assertTrue(tmp.contains("+"));
        String body = String.join("\n",
                "USER PIN=240\tName=Ravi Kumar\tPri=0\tPasswd=\tCard=[0012345678]\tGrp=1\tTZ=0000000000000000",
                "PIN=241\tName=Meena\tPrivilege=14\tCard=\tPassword=1234",
                "user uid=3\tcardno=0\tpin=242\tpassword=\tgroup=1\tname=Arun\tprivilege=0",
                "USER PIN=243 Name=Two Words Pri=0 Passwd= Card=",
                "FP PIN=240\tFID=6\tSize=40\tValid=1\tTMP=" + tmp,
                "BIODATA Pin=241\tNo=1\tIndex=0\tValid=1\tDuress=0\tType=1\tMajorVer=12\tMinorVer=0\tFormat=0\tTmp=" + tmp,
                "BIODATA Pin=241\tNo=0\tIndex=0\tValid=1\tDuress=0\tType=9\tMajorVer=5\tTmp=" + tmp,
                "FACE PIN=240\tFID=50\tSize=40\tValid=1\tTMP=" + tmp,
                "OPLOG 4\t0\t2026-12-26 10:00:00\t0\t0\t0\t0",
                "PIN=244\tFID=2\tSize=40\tValid=1\tTMP=" + tmp.replace('+', ' '),
                "garbage");
        var r = DevicePushProtocol.parseUserData(body);
        assertEquals(4, r.users().size());
        assertEquals("240", r.users().get(0).pin());
        assertEquals("Ravi Kumar", r.users().get(0).name());
        assertEquals(0, r.users().get(0).privilege());
        assertEquals("0012345678", r.users().get(0).card());
        assertFalse(r.users().get(0).hasPassword());
        assertEquals(14, r.users().get(1).privilege());
        assertTrue(r.users().get(1).hasPassword());
        assertEquals("1234", r.users().get(1).password());
        assertNull(r.users().get(0).password());
        assertEquals("Arun", r.users().get(2).name());
        assertNull(r.users().get(2).card());
        assertEquals("Two Words", r.users().get(3).name());

        assertEquals(3, r.fingerprints().size());
        assertEquals(2, r.faces().size(), "the FACE line and the visible-light BIODATA line are faces");
        assertEquals("FP", r.fingerprints().get(0).format());
        assertEquals(6, r.fingerprints().get(0).finger());
        assertEquals("BIODATA", r.fingerprints().get(1).format());
        assertEquals("12", r.fingerprints().get(1).majorVer());
        assertEquals("244", r.fingerprints().get(2).pin());
        assertEquals(tmp, r.fingerprints().get(2).template());
        assertEquals(2, r.otherLines());
    }

    @Test
    @DisplayName("a copied person carries name, admin level, password and card; missing ones are left out")
    void copyUser() {
        assertEquals("DATA UPDATE USERINFO PIN=240\tName=RAVI KUMAR\tPri=14\tPasswd=4321\tCard=12345678",
                DevicePushProtocol.copyUserText("240", "RAVI KUMAR", 14, "12345678", "4321"));
        assertEquals("DATA UPDATE USERINFO PIN=240\tName=A B\tPri=0",
                DevicePushProtocol.copyUserText("240", "A\tB", 0, null, " "));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.copyUserText("240", "A", 15, null, null));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.copyUserText("240", "A", 0, null, "12\t34"));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.copyUserText("240", "A", 0, "12a", null));
        assertThrows(IllegalArgumentException.class, () -> DevicePushProtocol.formatCommand(1, "COPY_USER", "copy:1:240"));
    }
}

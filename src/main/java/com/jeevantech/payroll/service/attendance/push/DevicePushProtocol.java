package com.jeevantech.payroll.service.attendance.push;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The wire format of the eSSL / ZKTeco "push" (ADMS) protocol: what a machine sends and how we answer.
 *
 * <p>Pure text handling with no database and no Spring, so every rule here can be tested with plain
 * strings. The shapes follow ZKTeco's PUSH SDK description; the first real machine that connects is
 * captured and checked against them (the raw line is always stored, so nothing depends on this
 * parser being perfect).
 */
public final class DevicePushProtocol {

    private DevicePushProtocol() {
    }

    /** Most unreadable lines kept from one upload; the count still covers all of them. */
    private static final int MAX_REJECTED_KEPT = 500;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd H:mm:ss");

    /** Serial numbers are short and plain. Anything else is not a machine we want a row for. */
    private static final Pattern SERIAL = Pattern.compile("^[A-Za-z0-9_\\-]{3,64}$");
    private static final Pattern PIN = Pattern.compile("^[A-Za-z0-9_\\-.]{1,50}$");

    /** One punch line: who, when, and the codes the machine attached. */
    public record AttLine(String pin, LocalDateTime deviceTime, String status, String verify,
                          String workCode, String raw) {
    }

    /** The lines that parsed, and how many did not (and a few examples, for the device log). */
    public record AttlogParse(List<AttLine> lines, int rejected, List<String> rejectedSamples,
                              List<String> rejectedLines) {
    }

    /** What a machine reports about itself in its "INFO=" parameter. All parts may be absent. */
    /**
     * What a machine says about itself on each call. The fingerprint and face counts and systems are
     * empty when the machine does not report them (fingerprint-only machines send no face fields).
     */
    public record DeviceInfo(String firmware, Integer userCount, Integer logCount, Integer fingerprintCount,
                             Integer faceCount, String fingerprintAlgorithm, String faceAlgorithm) {
        public DeviceInfo(String firmware, Integer userCount, Integer logCount) {
            this(firmware, userCount, logCount, null, null, null, null);
        }
    }

    /** The result a machine reports for a command it ran. */
    public record CommandResult(long commandId, int returnCode, String command) {
    }

    public static boolean isValidSerial(String serial) {
        return serial != null && SERIAL.matcher(serial).matches();
    }

    /**
     * Parses the body of an ATTLOG upload. Each line is {@code PIN <tab> time <tab> status <tab>
     * verify <tab> workcode ...}. Some firmware separates with spaces instead of tabs, which is why
     * the time is looked for as two tokens when the tab split leaves too few fields.
     */
    public static AttlogParse parseAttlog(String body) {
        List<AttLine> lines = new ArrayList<>();
        List<String> samples = new ArrayList<>();
        List<String> rejectedLines = new ArrayList<>();
        int rejected = 0;
        if (body == null || body.isBlank()) {
            return new AttlogParse(lines, 0, samples, List.of());
        }
        for (String rawLine : body.split("\\r?\\n")) {
            String line = rawLine.strip();
            if (line.isEmpty()) {
                continue;
            }
            AttLine parsed = parseAttLine(line);
            if (parsed == null) {
                rejected++;
                if (rejectedLines.size() < MAX_REJECTED_KEPT) {
                    rejectedLines.add(line.length() > 500 ? line.substring(0, 500) : line);
                }
                if (samples.size() < 3) {
                    samples.add(line.length() > 120 ? line.substring(0, 120) : line);
                }
            } else {
                lines.add(parsed);
            }
        }
        return new AttlogParse(lines, rejected, samples, rejectedLines);
    }

    static AttLine parseAttLine(String line) {
        String[] f = line.split("\t", -1);
        String pin;
        String timeText;
        int next;
        if (f.length >= 2 && looksLikeTime(f[1].strip())) {
            pin = f[0].strip();
            timeText = f[1].strip();
            next = 2;
        } else {
            // Space separated: PIN 2026-12-23 09:01:02 0 1 ...
            String[] w = line.split("\\s+");
            if (w.length < 3 || !looksLikeTime(w[1] + " " + w[2])) {
                return null;
            }
            pin = w[0];
            timeText = w[1] + " " + w[2];
            next = 3;
            f = w;
        }
        if (!PIN.matcher(pin).matches()) {
            return null;
        }
        LocalDateTime time;
        try {
            time = LocalDateTime.parse(timeText, TIME);
        } catch (DateTimeParseException e) {
            return null;
        }
        return new AttLine(pin, time, field(f, next), field(f, next + 1), field(f, next + 2),
                line.length() > 500 ? line.substring(0, 500) : line);
    }

    private static boolean looksLikeTime(String s) {
        // 18 or 19 characters: some firmware writes the hour without a leading zero (9:01:00).
        return (s.length() == 18 || s.length() == 19) && s.charAt(4) == '-' && s.charAt(10) == ' '
                && s.indexOf(':') > 10;
    }

    private static String field(String[] f, int i) {
        if (i >= f.length) {
            return null;
        }
        String v = f[i].strip();
        return v.isEmpty() ? null : (v.length() > 20 ? v.substring(0, 20) : v);
    }

    /**
     * IN or OUT from the machine's status code. 0 check-in, 3 break-in and 4 overtime-in are
     * arrivals; 1 check-out, 2 break-out and 5 overtime-out are departures. Anything else is read as
     * an arrival, as the sync path always has: discarding a punch the employee really made is worse.
     * The machine's registered type still overrides this when the punch becomes attendance.
     */
    public static String directionOf(String statusCode) {
        if (statusCode == null) {
            return "IN";
        }
        return switch (statusCode.strip().toUpperCase()) {
            case "1", "2", "5", "OUT" -> "OUT";
            default -> "IN";
        };
    }

    /** The reply to a machine's first request (the "options" exchange). */
    public static String handshakeResponse(String serial, int heartbeatSeconds) {
        return handshakeResponse(serial, heartbeatSeconds, null);
    }

    /**
     * As above, with a TimeZone line when {@code timeZone} is set. The value is passed through as
     * configured (it must be a short number, possibly signed or with a decimal point); anything else
     * is left out rather than sent to a machine.
     */
    public static String handshakeResponse(String serial, int heartbeatSeconds, String timeZone) {
        return "GET OPTION FROM: " + serial + "\n"
                + timeZoneLine(timeZone)
                + "ATTLOGStamp=None\n"
                + "OPERLOGStamp=9999\n"
                + "ATTPHOTOStamp=None\n"
                + "ErrorDelay=60\n"
                + "Delay=" + heartbeatSeconds + "\n"
                + "TransTimes=00:00;14:05\n"
                + "TransInterval=1\n"
                + "TransFlag=TransData AttLog\tOpLog\n"
                + "Realtime=1\n"
                + "Encrypt=0\n";
    }

    /** Newer firmware asks for its settings with {@code GET /iclock/push}; same idea, other keys. */
    public static String pushConfigResponse(int heartbeatSeconds) {
        return pushConfigResponse(heartbeatSeconds, null);
    }

    public static String pushConfigResponse(int heartbeatSeconds, String timeZone) {
        return "ServerVersion=3.0.1\n"
                + timeZoneLine(timeZone)
                + "ServerName=ADMS\n"
                + "PushVersion=3.0.1\n"
                + "ErrorDelay=60\n"
                + "RequestDelay=" + heartbeatSeconds + "\n"
                + "TransTimes=00:00;14:05\n"
                + "TransInterval=1\n"
                + "TransTables=User Transaction\n"
                + "Realtime=1\n"
                + "TimeoutSec=10\n";
    }

    private static final Pattern TIME_ZONE = Pattern.compile("^[+-]?\\d{1,5}(\\.\\d{1,2})?$");

    static String timeZoneLine(String timeZone) {
        if (timeZone == null || !TIME_ZONE.matcher(timeZone.strip()).matches()) {
            return "";
        }
        return "TimeZone=" + timeZone.strip() + "\n";
    }

    /** Parses {@code INFO=firmware,users,fingerprints,logs,ip,...}. Tolerant of short or odd values. */
    public static DeviceInfo parseInfo(String info) {
        if (info == null || info.isBlank()) {
            return new DeviceInfo(null, null, null);
        }
        String[] p = info.split(",", -1);
        String firmware = p[0].strip();
        if (firmware.length() > 100) {
            firmware = firmware.substring(0, 100);
        }
        // Ver,users,fingerprints,punches,IP,fingerprint system,face system,face templates per person,faces,...
        return new DeviceInfo(firmware.isEmpty() ? null : firmware, intAt(p, 1), intAt(p, 3), intAt(p, 2),
                intAt(p, 8), versionAt(p, 5), versionAt(p, 6));
    }

    private static final Pattern VERSION = Pattern.compile("^[0-9][0-9.]{0,19}$");

    /** An algorithm version such as 10 or 7; anything else (or 0, meaning none) is empty. */
    private static String versionAt(String[] p, int i) {
        if (i >= p.length) {
            return null;
        }
        String v = p[i].strip();
        return VERSION.matcher(v).matches() && !v.matches("0+(\\.0+)?") ? v : null;
    }

    private static Integer intAt(String[] p, int i) {
        if (i >= p.length) {
            return null;
        }
        try {
            int v = Integer.parseInt(p[i].strip());
            return v >= 0 ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** One command line as the machine expects it: {@code C:<id>:<command>}. */
    public static String formatCommand(long commandId, String commandType, String payload) {
        return "C:" + commandId + ":" + commandText(commandType, payload);
    }

    /**
     * The command text for one of the commands we allow. SYNC_LOGS carries
     * {@code "<start>|<end>"} in {@code yyyy-MM-dd HH:mm:ss}. There is deliberately no free-text
     * command: what an administrator can ask a machine to do is a short fixed list.
     */
    static String commandText(String commandType, String payload) {
        return switch (commandType) {
            case "SYNC_LOGS" -> {
                String[] range = payload == null ? new String[0] : payload.split("\\|");
                if (range.length != 2) {
                    throw new IllegalArgumentException("SYNC_LOGS needs a start and an end time");
                }
                try {
                    LocalDateTime.parse(range[0], TIME);
                    LocalDateTime.parse(range[1], TIME);
                } catch (DateTimeParseException e) {
                    throw new IllegalArgumentException("SYNC_LOGS times must look like 2026-12-23 09:00:00", e);
                }
                yield "DATA QUERY ATTLOG StartTime=" + range[0] + "\tEndTime=" + range[1];
            }
            case "REBOOT" -> "REBOOT";
            case "INFO" -> "INFO";
            case "CHECK" -> "CHECK";
            case "QUERY_USERS" -> "DATA QUERY USERINFO";
            case "QUERY_FINGERPRINTS" -> fingerprintQueryText(payload);
            case "DELETE_USER" -> "DATA DELETE USERINFO PIN=" + requirePin(payload);
            case "SET_USER" -> setUserText(payload);
            // The template is looked up when the command is sent; see fingerprintText.
            case "PUT_FINGERPRINT" -> throw new IllegalArgumentException("A fingerprint command needs its template");
            case "COPY_USER" -> throw new IllegalArgumentException("A copy needs the person's details");
            case "QUERY_FACES" -> faceQueryText(payload);
            case "PUT_FACE" -> throw new IllegalArgumentException("A face command needs its template");
            default -> throw new IllegalArgumentException("Unknown command: " + commandType);
        };
    }

    /** A command whose text was built elsewhere (a fingerprint write), in the machine's line shape. */
    public static String formatResolved(long commandId, String text) {
        if (text == null || text.isBlank() || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Bad command text");
        }
        return "C:" + commandId + ":" + text;
    }

    // ── people and fingerprints on a machine ────────────────────────────────────────────────

    /** Longest name the machines keep; longer names are cut, as the machine itself would. */
    public static final int MAX_MACHINE_NAME = 24;
    private static final Pattern CARD = Pattern.compile("^\\d{1,20}$");
    private static final Pattern TEMPLATE = Pattern.compile("^[A-Za-z0-9+/=]{16,20000}$");
    /** Face templates are larger than fingerprints. */
    private static final Pattern FACE_TEMPLATE = Pattern.compile("^[A-Za-z0-9+/=]{16,100000}$");
    /** BIODATA types that are faces: 2 = face, 9 = visible-light face. */
    private static final java.util.Set<Integer> FACE_TYPES = java.util.Set.of(2, 9);
    /** How many ways of asking for a face there are; see faceQueryText. */
    public static final int FACE_QUERY_WAYS = 3;
    /** A machine password: letters and digits only, so it can never break the command line. */
    private static final Pattern PASSWORD = Pattern.compile("^[A-Za-z0-9]{1,16}$");

    /**
     * A person exactly as another machine has them: name, admin level, password and card. The
     * password and card are left out when there is none, so whatever the target has is kept.
     */
    public static String copyUserText(String pin, String name, int privilege, String card, String password) {
        if (privilege < 0 || privilege > 14) {
            throw new IllegalArgumentException("Bad privilege");
        }
        StringBuilder out = new StringBuilder("DATA UPDATE USERINFO PIN=").append(requirePin(pin))
                .append("\tName=").append(machineName(name))
                .append("\tPri=").append(privilege);
        if (password != null && !password.isBlank()) {
            if (!PASSWORD.matcher(password.strip()).matches()) {
                throw new IllegalArgumentException("Bad password");
            }
            out.append("\tPasswd=").append(password.strip());
        }
        if (card != null && !card.isBlank()) {
            if (!CARD.matcher(card.strip()).matches()) {
                throw new IllegalArgumentException("Bad card number");
            }
            out.append("\tCard=").append(card.strip());
        }
        return out.toString();
    }

    /**
     * Asks for one person's face. Firmware differs in how it is asked, so there are three ways, tried
     * in turn when a machine says it does not understand one: the FACE table (older face machines),
     * then BIODATA type 2 (face), then BIODATA type 9 (visible-light face). Payload: pin|way.
     */
    static String faceQueryText(String payload) {
        String[] p = payload == null ? new String[]{null} : payload.split("\\|", -1);
        int way;
        try {
            way = p.length == 2 ? Integer.parseInt(p[1]) : -1;
        } catch (NumberFormatException e) {
            way = -1;
        }
        String pin = requirePin(p[0]);
        return switch (way) {
            case 1 -> "DATA QUERY FACE PIN=" + pin;
            case 2 -> "DATA QUERY BIODATA Type=2\tPIN=" + pin;
            case 3 -> "DATA QUERY BIODATA Type=9\tPIN=" + pin;
            default -> throw new IllegalArgumentException("Bad face read: " + payload);
        };
    }

    /** Writes a stored face template the way the machine it came from sent it. */
    public static String faceText(String pin, String format, int bioType, int no, int index, String template,
                                  Integer size, Integer valid, String majorVer, String minorVer) {
        requirePin(pin);
        if (template == null || !FACE_TEMPLATE.matcher(template).matches()) {
            throw new IllegalArgumentException("Bad face template");
        }
        int v = valid == null ? 1 : valid;
        if ("BIODATA".equals(format)) {
            if (!FACE_TYPES.contains(bioType) || no < 0 || index < 0) {
                throw new IllegalArgumentException("Bad face template");
            }
            return "DATA UPDATE BIODATA Pin=" + pin.strip() + "\tNo=" + no + "\tIndex=" + index + "\tValid=" + v
                    + "\tDuress=0\tType=" + bioType + "\tMajorVer=" + digits(majorVer, "0")
                    + "\tMinorVer=" + digits(minorVer, "0") + "\tFormat=0\tTmp=" + template;
        }
        if (index < 0 || index > 99) {
            throw new IllegalArgumentException("Bad face template");
        }
        int bytes = size != null && size > 0 ? size : decodedLength(template, null);
        return "DATA UPDATE FACE PIN=" + pin.strip() + "\tFID=" + index + "\tSIZE=" + bytes + "\tVALID=" + v
                + "\tTMP=" + template;
    }

    /** Finger numbers a machine uses: 0 to 9, one for each finger. */
    public static final int FINGERS = 10;

    /** What a fingerprint read carries: the person, and the finger asked for ({@code "240|3"}). */
    public static String fingerprintQueryPayload(String pin, int finger) {
        if (finger < 0 || finger >= FINGERS) {
            throw new IllegalArgumentException("Finger must be 0 to 9");
        }
        return requirePin(pin) + "|" + finger;
    }

    /**
     * Asks for one finger by number. Without a finger number some firmware sends only one finger,
     * so each finger is asked for on its own. A payload with only a person (older reads) still asks
     * for the person without a number.
     */
    static String fingerprintQueryText(String payload) {
        String[] p = payload == null ? new String[]{null} : payload.split("\\|", -1);
        if (p.length == 1) {
            return "DATA QUERY FINGERTMP PIN=" + requirePin(p[0]);
        }
        int finger;
        try {
            finger = p.length == 2 ? Integer.parseInt(p[1]) : -1;
        } catch (NumberFormatException e) {
            finger = -1;
        }
        if (finger < 0 || finger >= FINGERS) {
            throw new IllegalArgumentException("Bad fingerprint read: " + payload);
        }
        return "DATA QUERY FINGERTMP PIN=" + requirePin(p[0]) + "\tFingerID=" + finger;
    }

    static String requirePin(String pin) {
        if (pin == null || !PIN.matcher(pin.strip()).matches()) {
            throw new IllegalArgumentException("Bad machine ID: " + pin);
        }
        return pin.strip();
    }

    public static boolean isValidPin(String pin) {
        return pin != null && PIN.matcher(pin.strip()).matches();
    }

    /** A name as the machine can hold it: no tabs, line breaks or separators, at most 24 characters. */
    public static String machineName(String name) {
        if (name == null) {
            return "";
        }
        String clean = name.replaceAll("[\\t\\r\\n|=]", " ").replaceAll("\\p{Cntrl}", "").replaceAll(" {2,}", " ").strip();
        return clean.length() > MAX_MACHINE_NAME ? clean.substring(0, MAX_MACHINE_NAME).strip() : clean;
    }

    /** {@code pin|name|privilege|card}; the card may be empty, and is then left as it is on the machine. */
    public static String setUserPayload(String pin, String name, int privilege, String card) {
        String c = card == null ? "" : card.strip();
        return requirePin(pin) + "|" + machineName(name) + "|" + Math.max(0, privilege) + "|"
                + (CARD.matcher(c).matches() ? c : "");
    }

    static String setUserText(String payload) {
        String[] p = payload == null ? new String[0] : payload.split("\\|", -1);
        if (p.length != 4) {
            throw new IllegalArgumentException("SET_USER needs pin|name|privilege|card");
        }
        String pin = requirePin(p[0]);
        int privilege;
        try {
            privilege = Integer.parseInt(p[2].strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Bad privilege", e);
        }
        if (privilege < 0 || privilege > 14) {
            throw new IllegalArgumentException("Bad privilege");
        }
        StringBuilder out = new StringBuilder("DATA UPDATE USERINFO PIN=").append(pin)
                .append("\tName=").append(machineName(p[1]))
                .append("\tPri=").append(privilege);
        String card = p[3].strip();
        if (!card.isEmpty()) {
            if (!CARD.matcher(card).matches()) {
                throw new IllegalArgumentException("Bad card number");
            }
            out.append("\tCard=").append(card);
        }
        return out.toString();
    }

    /**
     * The line that writes a stored fingerprint to a machine, in the same dialect the template was
     * read in: FINGERTMP for older firmware, BIODATA for newer. Size is the decoded template length,
     * which is what the machine checks.
     */
    public static String fingerprintText(String pin, int finger, String template, Integer size, Integer valid,
                                         String format, String majorVer, String minorVer) {
        requirePin(pin);
        if (finger < 0 || finger > 9) {
            throw new IllegalArgumentException("Finger must be 0 to 9");
        }
        if (template == null || !TEMPLATE.matcher(template).matches()) {
            throw new IllegalArgumentException("Bad fingerprint template");
        }
        int bytes = decodedLength(template, size);
        int v = valid == null ? 1 : valid;
        if ("BIODATA".equals(format)) {
            return "DATA UPDATE BIODATA Pin=" + pin.strip() + "\tNo=" + finger + "\tIndex=0\tValid=" + v
                    + "\tDuress=0\tType=1\tMajorVer=" + digits(majorVer, "10") + "\tMinorVer=" + digits(minorVer, "0")
                    + "\tFormat=0\tTmp=" + template;
        }
        return "DATA UPDATE FINGERTMP PIN=" + pin.strip() + "\tFID=" + finger + "\tSize=" + bytes + "\tValid=" + v
                + "\tTMP=" + template;
    }

    private static int decodedLength(String template, Integer fallback) {
        try {
            return java.util.Base64.getDecoder().decode(template).length;
        } catch (IllegalArgumentException e) {
            return fallback == null ? template.length() : fallback;
        }
    }

    private static String digits(String s, String fallback) {
        return s != null && s.strip().matches("\\d{1,4}") ? s.strip() : fallback;
    }

    /** A person a machine reported. */
    public record MachineUserLine(String pin, String name, Integer privilege, String card, boolean hasPassword,
                                  String password) {
    }

    /** A fingerprint template a machine reported. */
    public record FingerprintLine(String pin, int finger, String template, Integer size, Integer valid,
                                  String format, String majorVer, String minorVer) {
    }

    /**
     * A face template a machine reported, as it sent it: a FACE line (index = FID), or a BIODATA line
     * with a face type (2 = face, 9 = visible-light face; no and index as sent).
     */
    public record FaceLine(String pin, String format, int bioType, int no, int index, String template,
                           Integer size, Integer valid, String majorVer, String minorVer) {
    }

    public record UserDataParse(List<MachineUserLine> users, List<FingerprintLine> fingerprints, int otherLines,
                                List<FaceLine> faces) {
        public UserDataParse(List<MachineUserLine> users, List<FingerprintLine> fingerprints, int otherLines) {
            this(users, fingerprints, otherLines, List.of());
        }
    }

    private static final Pattern LEADING_WORD = Pattern.compile("^([A-Za-z_]+)\\s+(?=\\w+=)");
    private static final Pattern SPACED_PAIR = Pattern.compile("(\\w+)=(.*?)(?=\\s+\\w+=|$)");

    /**
     * Reads the people and fingerprint templates in an upload. Machines send these in several
     * dialects, so every one seen in the wild is accepted:
     * <ul>
     *   <li>{@code USER PIN=1\tName=Ravi\tPri=0\tPasswd=\tCard=[0012345678]} (operation log, older firmware)</li>
     *   <li>{@code PIN=1\tName=Ravi\tPrivilege=0\tCard=} (USERINFO table)</li>
     *   <li>{@code user uid=1\tcardno=\tpin=1\tpassword=\tname=Ravi\tprivilege=0} (newer firmware)</li>
     *   <li>{@code FP PIN=1\tFID=6\tSize=1184\tValid=1\tTMP=...} (older fingerprint)</li>
     *   <li>{@code BIODATA Pin=1\tNo=6\tIndex=0\tValid=1\tDuress=0\tType=1\tMajorVer=10\t...\tTmp=...} (newer)</li>
     * </ul>
     * Keys are read without regard to case; pairs may be separated by tabs or spaces. Face and palm
     * templates and operation records are counted as "other" and not kept.
     */
    public static UserDataParse parseUserData(String body) {
        List<MachineUserLine> users = new ArrayList<>();
        List<FingerprintLine> prints = new ArrayList<>();
        List<FaceLine> faces = new ArrayList<>();
        int other = 0;
        if (body == null || body.isBlank()) {
            return new UserDataParse(users, prints, 0, faces);
        }
        for (String rawLine : body.split("\\r?\\n")) {
            String line = rawLine.strip();
            if (line.isEmpty()) {
                continue;
            }
            String head = "";
            java.util.regex.Matcher m = LEADING_WORD.matcher(line);
            if (m.find()) {
                head = m.group(1).toUpperCase(java.util.Locale.ROOT);
                line = line.substring(m.end());
            }
            Map<String, String> kv = pairs(line);
            String pin = kv.get("pin");
            if (pin == null || !PIN.matcher(pin).matches() || head.equals("OPLOG")) {
                other++;
                continue;
            }
            String tmp = first(kv, "tmp", "template");
            if (tmp != null) {
                // Base64 has no spaces: a space here is a '+' that URL decoding turned into one.
                tmp = tmp.replace(' ', '+');
                String type = kv.get("type");
                Integer bioType = intOf(type);
                boolean faceLine = head.equals("FACE") || (bioType != null && FACE_TYPES.contains(bioType));
                if (faceLine) {
                    if (!FACE_TEMPLATE.matcher(tmp).matches()) {
                        other++;
                        continue;
                    }
                    if (head.equals("FACE")) {
                        Integer fid = intOf(first(kv, "fid", "index"));
                        if (fid == null || fid < 0 || fid > 99) {
                            other++;
                            continue;
                        }
                        faces.add(new FaceLine(pin, "FACE", 0, 0, fid, tmp, intOf(kv.get("size")),
                                intOf(kv.get("valid")), null, null));
                    } else {
                        Integer no = intOf(kv.get("no"));
                        Integer index = intOf(kv.get("index"));
                        faces.add(new FaceLine(pin, "BIODATA", bioType, no == null ? 0 : no, index == null ? 0 : index,
                                tmp, intOf(kv.get("size")), intOf(kv.get("valid")), kv.get("majorver"), kv.get("minorver")));
                    }
                    continue;
                }
                Integer finger = intOf(first(kv, "fid", "no", "fingerid"));
                if ((type != null && !type.equals("1")) || finger == null || finger < 0 || finger > 9
                        || !TEMPLATE.matcher(tmp).matches() || head.equals("FACE")) {
                    other++;
                    continue;
                }
                String format = head.equals("BIODATA") || kv.containsKey("majorver")
                        ? "BIODATA" : "FP";
                prints.add(new FingerprintLine(pin, finger, tmp, intOf(kv.get("size")), intOf(kv.get("valid")),
                        format, kv.get("majorver"), kv.get("minorver")));
                continue;
            }
            if (!head.isEmpty() && !head.equals("USER") && !head.equals("USERINFO") && !head.equals("ENROLL_USER")) {
                other++;
                continue;
            }
            String name = first(kv, "name");
            String password = first(kv, "passwd", "password");
            users.add(new MachineUserLine(pin, name == null ? null : (name.length() > 100 ? name.substring(0, 100) : name),
                    intOf(first(kv, "pri", "privilege")), cardOf(first(kv, "card", "cardno")),
                    password != null && !password.isBlank() && !password.equals("0"),
                    password != null && PASSWORD.matcher(password.strip()).matches() && !password.strip().equals("0")
                            ? password.strip() : null));
        }
        return new UserDataParse(users, prints, other, faces);
    }

    private static Map<String, String> pairs(String line) {
        Map<String, String> out = new LinkedHashMap<>();
        if (line.indexOf('\t') >= 0) {
            for (String part : line.split("\t")) {
                int eq = part.indexOf('=');
                if (eq > 0) {
                    String key = part.substring(0, eq).strip().toLowerCase(java.util.Locale.ROOT);
                    String value = part.substring(eq + 1);
                    // A template keeps its leading spaces: they are '+' signs that URL decoding turned into spaces.
                    out.putIfAbsent(key, key.equals("tmp") || key.equals("template") ? value.stripTrailing() : value.strip());
                }
            }
            return out;
        }
        java.util.regex.Matcher m = SPACED_PAIR.matcher(line);
        while (m.find()) {
            out.putIfAbsent(m.group(1).toLowerCase(java.util.Locale.ROOT), m.group(2).strip());
        }
        return out;
    }

    private static String first(Map<String, String> kv, String... keys) {
        for (String k : keys) {
            String v = kv.get(k);
            if (v != null) {
                return v;
            }
        }
        return null;
    }

    private static Integer intOf(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(s.strip());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Card numbers come as 12345678, [0012345678] or 0 (no card). */
    static String cardOf(String raw) {
        if (raw == null) {
            return null;
        }
        String digits = raw.replaceAll("[\\[\\]\\s]", "");
        if (!digits.matches("\\d{1,20}") || digits.matches("0+")) {
            return null;
        }
        return digits;
    }

    public static String syncLogsPayload(LocalDateTime from, LocalDateTime to) {
        return from.format(TIME) + "|" + to.format(TIME);
    }

    /**
     * Parses the body a machine posts to {@code devicecmd}: lines like
     * {@code ID=12&Return=0&CMD=DATA}, one per finished command.
     */
    public static List<CommandResult> parseCommandResults(String body) {
        List<CommandResult> out = new ArrayList<>();
        if (body == null) {
            return out;
        }
        for (String line : body.split("\\r?\\n")) {
            if (line.isBlank()) {
                continue;
            }
            Map<String, String> kv = new LinkedHashMap<>();
            for (String part : line.strip().split("&")) {
                int eq = part.indexOf('=');
                if (eq > 0) {
                    kv.put(part.substring(0, eq).strip().toUpperCase(), part.substring(eq + 1).strip());
                }
            }
            try {
                long id = Long.parseLong(kv.getOrDefault("ID", ""));
                int rc = Integer.parseInt(kv.getOrDefault("RETURN", "0"));
                out.add(new CommandResult(id, rc, kv.get("CMD")));
            } catch (NumberFormatException ignored) {
                // not a command result line
            }
        }
        return out;
    }
}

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
    public record DeviceInfo(String firmware, Integer userCount, Integer logCount) {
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
        return new DeviceInfo(firmware.isEmpty() ? null : firmware, intAt(p, 1), intAt(p, 3));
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
            default -> throw new IllegalArgumentException("Unknown command: " + commandType);
        };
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

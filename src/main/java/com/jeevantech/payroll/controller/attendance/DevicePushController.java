package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.service.attendance.push.DevicePushService;
import com.jeevantech.payroll.service.attendance.push.DevicePushService.Reply;
import com.jeevantech.payroll.service.attendance.push.PushRateLimiter;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The address biometric machines call (eSSL / ZKTeco "push"). Open to the internet by necessity, so
 * it does almost nothing on its own: every call goes through {@link DevicePushService}, which only
 * trusts serial numbers an administrator has approved.
 *
 * <p>Each path is served both with and without the {@code /iclock} prefix, because a reverse proxy
 * may or may not strip it before the request reaches us, and with a {@code .aspx} ending as well:
 * some eSSL firmware (seen on the X2008) calls {@code /iclock/cdata.aspx}. The machines speak plain text, not JSON,
 * so none of this uses the usual response wrapper.
 */
@Slf4j
@Hidden
@RestController
@RequiredArgsConstructor
public class DevicePushController {

    private static final int MAX_BODY_BYTES = 2 * 1024 * 1024;

    private final DevicePushService pushService;
    private final PushRateLimiter rateLimiter;

    /** Last time each machine's refusal was logged, so a machine retrying every 15 seconds is one line, not hundreds. */
    private final Map<String, Long> lastRefusalLog = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long REFUSAL_LOG_EVERY_MS = 10 * 60 * 1000L;

    /** GET = the machine asking for its settings; POST = a table upload (punches, users, ...). */
    @RequestMapping(value = {"/iclock/cdata", "/cdata", "/iclock/cdata.aspx", "/cdata.aspx"}, method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<String> cdata(HttpServletRequest request) {
        return handle(request, (serial, ip, query, body) -> {
            if ("POST".equals(request.getMethod())) {
                return pushService.upload(serial, ip, query.get("TABLE"), body.get());
            }
            return pushService.handshake(serial, ip, query.get("DEVICENAME") != null
                    ? query.get("DEVICENAME") : query.get("MODEL"));
        });
    }

    @RequestMapping(value = {"/iclock/getrequest", "/getrequest", "/iclock/getrequest.aspx", "/getrequest.aspx"}, method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<String> getRequest(HttpServletRequest request) {
        return handle(request, (serial, ip, query, body) -> pushService.heartbeat(serial, ip, query.get("INFO")));
    }

    @RequestMapping(value = {"/iclock/devicecmd", "/devicecmd", "/iclock/devicecmd.aspx", "/devicecmd.aspx"}, method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<String> deviceCmd(HttpServletRequest request) {
        return handle(request, (serial, ip, query, body) -> {
            String text = "POST".equals(request.getMethod()) ? body.get() : request.getQueryString();
            return pushService.commandResult(serial, ip, decode(text));
        });
    }

    /** Newer firmware posts the answer to a query (people, fingerprints) here. */
    @RequestMapping(value = {"/iclock/querydata", "/querydata", "/iclock/querydata.aspx", "/querydata.aspx"}, method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<String> queryData(HttpServletRequest request) {
        return handle(request, (serial, ip, query, body) -> pushService.queryData(serial, ip,
                query.get("TABLENAME"), "POST".equals(request.getMethod()) ? body.get() : ""));
    }

    @RequestMapping(value = {"/iclock/registry", "/registry", "/iclock/registry.aspx", "/registry.aspx"}, method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<String> registry(HttpServletRequest request) {
        return handle(request, (serial, ip, query, body) -> pushService.registry(serial, ip));
    }

    @RequestMapping(value = {"/iclock/push", "/push", "/iclock/push.aspx", "/push.aspx"}, method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<String> push(HttpServletRequest request) {
        return handle(request, (serial, ip, query, body) -> pushService.pushConfig(serial, ip));
    }

    /** Some firmware pings before anything else. No serial needed, nothing is recorded. */
    @RequestMapping(value = {"/iclock/ping", "/ping", "/iclock/ping.aspx", "/ping.aspx"}, method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<String> ping() {
        return reply(new Reply(200, "OK"));
    }

    /** Photo uploads are not stored; the machine is told it went through so it stops retrying. */
    @RequestMapping(value = {"/iclock/fdata", "/fdata", "/iclock/fdata.aspx", "/fdata.aspx"}, method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<String> fdata() {
        return reply(new Reply(200, "OK"));
    }

    // ── plumbing ─────────────────────────────────────────────────────────────────────────────

    @FunctionalInterface
    private interface Call {
        Reply run(String serial, String ip, Map<String, String> query, Body body);
    }

    /** The request body, read only if the call asks for it, and never more than the cap. */
    private static final class Body {
        private final HttpServletRequest request;
        private String text;
        private boolean tooLarge;

        Body(HttpServletRequest request) {
            this.request = request;
        }

        String get() {
            if (text == null) {
                text = read();
            }
            return text;
        }

        private String read() {
            try {
                byte[] bytes = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
                if (bytes.length > MAX_BODY_BYTES) {
                    tooLarge = true;
                    return "";
                }
                String raw = new String(bytes, StandardCharsets.UTF_8);
                if (!raw.isEmpty()) {
                    return raw;
                }
                // A form-encoded content type makes the container consume the body as parameters;
                // rebuild the text from whatever it did not take for the query string.
                return rebuildFromParameters(request);
            } catch (IOException e) {
                return "";
            }
        }
    }

    private ResponseEntity<String> handle(HttpServletRequest request, Call call) {
        String ip = request.getRemoteAddr();
        if (!rateLimiter.allow(ip)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).contentType(MediaType.TEXT_PLAIN)
                    .body("TOO MANY REQUESTS");
        }
        Map<String, String> query = parseQuery(request.getQueryString());
        String serial = query.get("SN");
        if (serial == null) {
            logRefusal("(none)", ip, request, HttpStatus.BAD_REQUEST.value());
            return reply(new Reply(HttpStatus.BAD_REQUEST.value(), "SN REQUIRED"));
        }
        Body body = new Body(request);
        try {
            Reply result = call.run(serial.strip(), ip, query, body);
            if (body.tooLarge) {
                return reply(new Reply(HttpStatus.PAYLOAD_TOO_LARGE.value(), "TOO LARGE"));
            }
            if (result.status() != HttpStatus.OK.value()) {
                logRefusal(serial.strip(), ip, request, result.status());
            }
            return reply(result);
        } catch (IllegalArgumentException e) {
            return reply(new Reply(HttpStatus.BAD_REQUEST.value(), "BAD REQUEST"));
        } catch (Exception e) {
            // 5xx: the machine keeps its data and tries again later, which is exactly what we want.
            log.error("Push: call from {} failed: {}", ip, e.getMessage(), e);
            return reply(new Reply(HttpStatus.INTERNAL_SERVER_ERROR.value(), "ERROR"));
        }
    }

    /**
     * One line per machine every ten minutes when we turn it away (not approved yet, bad request, ...),
     * so an administrator can see in the server log that a machine is calling and what it was told.
     */
    private void logRefusal(String serial, String ip, HttpServletRequest request, int status) {
        long now = System.currentTimeMillis();
        String key = serial + "|" + status;
        Long last = lastRefusalLog.get(key);
        if (last != null && now - last < REFUSAL_LOG_EVERY_MS) {
            return;
        }
        if (lastRefusalLog.size() > 1000) {
            lastRefusalLog.clear();
        }
        lastRefusalLog.put(key, now);
        String query = request.getQueryString();
        log.info("Push: machine call turned away: serial={} ip={} {} {} -> {} query={}", serial, ip,
                request.getMethod(), request.getRequestURI(), status,
                query == null ? "" : query.substring(0, Math.min(query.length(), 200)));
    }

    private static ResponseEntity<String> reply(Reply r) {
        return ResponseEntity.status(r.status()).contentType(MediaType.TEXT_PLAIN).body(r.body());
    }

    /** Query parameters by upper-cased name, read without touching the body. */
    static Map<String, String> parseQuery(String queryString) {
        Map<String, String> out = new LinkedHashMap<>();
        if (queryString == null || queryString.isEmpty()) {
            return out;
        }
        for (String pair : queryString.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int eq = pair.indexOf('=');
            String key = eq < 0 ? pair : pair.substring(0, eq);
            String value = eq < 0 ? "" : pair.substring(eq + 1);
            out.putIfAbsent(decode(key).toUpperCase(java.util.Locale.ROOT), decode(value));
        }
        return out;
    }

    private static String decode(String s) {
        if (s == null) {
            return "";
        }
        try {
            return URLDecoder.decode(s, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return s;
        }
    }

    private static String rebuildFromParameters(HttpServletRequest request) {
        Map<String, String> inQuery = parseQuery(request.getQueryString());
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String[]> e : request.getParameterMap().entrySet()) {
            if (inQuery.containsKey(e.getKey().toUpperCase(java.util.Locale.ROOT))) {
                continue;
            }
            String[] values = e.getValue();
            String value = values.length > 0 ? values[0] : "";
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(e.getKey());
            if (!value.isEmpty()) {
                sb.append('=').append(value);
            }
        }
        return sb.toString();
    }
}

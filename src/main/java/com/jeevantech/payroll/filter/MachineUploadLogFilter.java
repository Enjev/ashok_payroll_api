package com.jeevantech.payroll.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * Writes one line for a biometric machine's upload that fails or is slow, saying which machine and
 * table it was, how much the machine said it would send and how much actually arrived. The usual
 * request log only shows "POST /iclock/cdata.aspx - 400", which cannot tell two machines behind
 * the same address apart, nor a slow network from a machine that announces more than it sends.
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class MachineUploadLogFilter extends OncePerRequestFilter {

    static final long SLOW_MS = 10_000;
    private static final int PREVIEW_BYTES = 80;
    private static final Pattern SECRET = Pattern.compile("(?i)\\b(passwd|password|card|cardno|tmp|template)=[^\\t\\r\\n]*");
    private static final Pattern MACHINE_PATH = Pattern.compile(
            "^(/iclock)?/(cdata|getrequest|devicecmd|querydata|registry|push|ping|fdata)(\\.aspx)?/?$",
            Pattern.CASE_INSENSITIVE);

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equalsIgnoreCase(request.getMethod())
                || !MACHINE_PATH.matcher(request.getRequestURI()).matches();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long start = System.currentTimeMillis();
        CountingRequest counted = new CountingRequest(request);
        Throwable failure = null;
        try {
            chain.doFilter(counted, response);
        } catch (IOException | ServletException | RuntimeException e) {
            failure = e;
            throw e;
        } finally {
            long ms = System.currentTimeMillis() - start;
            int status = failure != null ? 500 : response.getStatus();
            String line = problem(request, status, ms, counted.stream, failure);
            if (line != null) {
                log.warn(line);
            }
        }
    }

    /** The line to log, or null when the upload went through in good time. */
    static String problem(HttpServletRequest request, int status, long ms, CountingStream stream, Throwable failure) {
        IOException readError = stream == null ? null : stream.error;
        if (status < 400 && ms < SLOW_MS && readError == null && failure == null) {
            return null;
        }
        String query = request.getQueryString();
        String error = readError != null ? describe(readError) : failure != null ? describe(failure) : "none";
        return "Push: upload problem: serial=" + param(query, "SN")
                + " path=" + request.getRequestURI()
                + " table=" + firstNonBlank(param(query, "table"), param(query, "tablename"))
                + " status=" + status
                + " ms=" + ms
                + " declaredBytes=" + request.getContentLengthLong()
                + " receivedBytes=" + (stream == null ? 0 : stream.count)
                + " bodyFinished=" + (stream != null && stream.finished)
                + " contentType=" + orNone(request.getContentType())
                + " transferEncoding=" + orNone(request.getHeader("Transfer-Encoding"))
                + " expect=" + orNone(request.getHeader("Expect"))
                + " readError=" + error
                + " start=\"" + (stream == null ? "" : stream.preview()) + "\"";
    }

    private static String describe(Throwable e) {
        String msg = e.getMessage();
        return e.getClass().getSimpleName() + (msg == null || msg.isBlank() ? "" : "(" + clip(msg, 120) + ")");
    }

    /** One query parameter, any letter case, decoded; "(none)" when absent. */
    static String param(String query, String name) {
        if (query == null) {
            return "(none)";
        }
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            String key = eq < 0 ? pair : pair.substring(0, eq);
            if (key.equalsIgnoreCase(name)) {
                String value = eq < 0 ? "" : pair.substring(eq + 1);
                try {
                    value = URLDecoder.decode(value, StandardCharsets.UTF_8);
                } catch (IllegalArgumentException ignored) {
                    // keep it as sent
                }
                return value.isBlank() ? "(none)" : clip(clean(value), 40);
            }
        }
        return "(none)";
    }

    private static String firstNonBlank(String a, String b) {
        return "(none)".equals(a) ? b : a;
    }

    private static String orNone(String s) {
        return s == null || s.isBlank() ? "(none)" : clip(clean(s), 80);
    }

    private static String clip(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    /** Tabs and line ends made visible, other control characters dropped, so the log stays one line. */
    static String clean(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            if (c == '\t') {
                sb.append("\\t");
            } else if (c == '\n') {
                sb.append("\\n");
            } else if (c == '\r') {
                sb.append("\\r");
            } else if (c == '"') {
                sb.append('\'');
            } else if (!Character.isISOControl(c)) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** The request with its body counted as it is read. */
    static final class CountingRequest extends HttpServletRequestWrapper {
        private CountingStream stream;

        CountingRequest(HttpServletRequest request) {
            super(request);
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            if (stream == null) {
                stream = new CountingStream(super.getInputStream());
            }
            return stream;
        }
    }

    static final class CountingStream extends ServletInputStream {
        private final ServletInputStream in;
        private final ByteArrayOutputStream head = new ByteArrayOutputStream();
        long count;
        boolean finished;
        IOException error;

        CountingStream(ServletInputStream in) {
            this.in = in;
        }

        @Override
        public int read() throws IOException {
            try {
                int b = in.read();
                if (b < 0) {
                    finished = true;
                } else {
                    count++;
                    if (head.size() < PREVIEW_BYTES) {
                        head.write(b);
                    }
                }
                return b;
            } catch (IOException e) {
                error = e;
                throw e;
            }
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            try {
                int n = in.read(b, off, len);
                if (n < 0) {
                    finished = true;
                } else {
                    count += n;
                    int room = PREVIEW_BYTES - head.size();
                    if (room > 0) {
                        head.write(b, off, Math.min(room, n));
                    }
                }
                return n;
            } catch (IOException e) {
                error = e;
                throw e;
            }
        }

        String preview() {
            // A person's line can carry their machine password, card or fingerprint; the log must not.
            return clean(SECRET.matcher(head.toString(StandardCharsets.UTF_8)).replaceAll("$1=***"));
        }

        @Override
        public boolean isFinished() {
            return finished || in.isFinished();
        }

        @Override
        public boolean isReady() {
            return in.isReady();
        }

        @Override
        public void setReadListener(ReadListener listener) {
            in.setReadListener(listener);
        }
    }
}

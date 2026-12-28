package com.jeevantech.payroll.filter;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Machine upload log")
class MachineUploadLogFilterTest {

    private final MachineUploadLogFilter filter = new MachineUploadLogFilter();

    private static MockHttpServletRequest upload(String uri, String query) {
        MockHttpServletRequest r = new MockHttpServletRequest("POST", uri);
        r.setQueryString(query);
        return r;
    }

    @Test
    @DisplayName("only machine POSTs are watched")
    void whichRequests() {
        assertFalse(filter.shouldNotFilter(upload("/iclock/cdata.aspx", "SN=A")));
        assertFalse(filter.shouldNotFilter(upload("/cdata", "SN=A")));
        assertFalse(filter.shouldNotFilter(upload("/iclock/devicecmd", "SN=A")));
        assertFalse(filter.shouldNotFilter(upload("/iclock/querydata.aspx", "SN=A")));
        assertTrue(filter.shouldNotFilter(upload("/api/v1/attendance-devices/1/people/read", "")));
        assertTrue(filter.shouldNotFilter(new MockHttpServletRequest("GET", "/iclock/cdata.aspx")));
    }

    @Test
    @DisplayName("a quick, successful upload is not logged")
    void quietWhenFine() throws Exception {
        MockHttpServletRequest r = upload("/iclock/cdata.aspx", "SN=BRM1&table=OPERLOG");
        r.setContent("USER PIN=1\tName=A".getBytes(StandardCharsets.UTF_8));
        MachineUploadLogFilter.CountingRequest counted = new MachineUploadLogFilter.CountingRequest(r);
        counted.getInputStream().readAllBytes();
        MachineUploadLogFilter.CountingStream s = (MachineUploadLogFilter.CountingStream) counted.getInputStream();
        assertNull(MachineUploadLogFilter.problem(r, 200, 120, s, null));
        assertEquals(17, s.count);
        assertTrue(s.finished);
    }

    @Test
    @DisplayName("a body that stops arriving is logged with what the machine promised and what came")
    void stalledBody() {
        MockHttpServletRequest r = upload("/iclock/cdata.aspx", "SN=BRM9183960114&table=OPERLOG&Stamp=9999");
        r.setContentType("text/plain");
        r.addHeader("Content-Length", "5000");
        r.setContent(new byte[0]);
        byte[] arrived = "USER PIN=7\tName=Ravi\n".getBytes(StandardCharsets.UTF_8);
        MachineUploadLogFilter.CountingStream s = new MachineUploadLogFilter.CountingStream(stalling(arrived));
        assertThrows(IOException.class, () -> s.readNBytes(10_000));

        String line = MachineUploadLogFilter.problem(r, 400, 60_014, s, null);
        assertNotNull(line);
        assertTrue(line.contains("serial=BRM9183960114"), line);
        assertTrue(line.contains("table=OPERLOG"), line);
        assertTrue(line.contains("status=400"), line);
        assertTrue(line.contains("ms=60014"), line);
        assertTrue(line.contains("receivedBytes=" + arrived.length), line);
        assertTrue(line.contains("bodyFinished=false"), line);
        assertTrue(line.contains("contentType=text/plain"), line);
        assertTrue(line.contains("readError=SocketTimeoutException(Read timed out)"), line);
        assertTrue(line.contains("start=\"USER PIN=7\\tName=Ravi\\n\""), line);
        assertFalse(line.contains("\n"), "one line in the log");
    }

    @Test
    @DisplayName("a slow upload is logged even when it went through")
    void slowButOk() {
        MockHttpServletRequest r = upload("/iclock/querydata", "SN=BRM1&tablename=user");
        String line = MachineUploadLogFilter.problem(r, 200, MachineUploadLogFilter.SLOW_MS + 1, null, null);
        assertNotNull(line);
        assertTrue(line.contains("table=user"), line);
        assertTrue(line.contains("readError=none"), line);
    }

    @Test
    @DisplayName("the filter passes the counted body on and logs a refused upload")
    void throughTheFilter() throws Exception {
        MockHttpServletRequest r = upload("/iclock/cdata.aspx", "SN=BRM1&table=ATTLOG");
        r.setContent("1\t2026-12-26 09:00:00\n".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse res = new MockHttpServletResponse();
        AtomicReference<String> seen = new AtomicReference<>();
        filter.doFilter(r, res, new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse resp) throws IOException {
                seen.set(new String(req.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
                ((jakarta.servlet.http.HttpServletResponse) resp).setStatus(400);
            }
        });
        assertEquals("1\t2026-12-26 09:00:00\n", seen.get());
        assertEquals(400, res.getStatus());
    }

    @Test
    @DisplayName("query values are decoded and kept on one line")
    void params() {
        assertEquals("BRM 1", MachineUploadLogFilter.param("sn=BRM%201&x=1", "SN"));
        assertEquals("(none)", MachineUploadLogFilter.param("x=1", "SN"));
        assertEquals("(none)", MachineUploadLogFilter.param(null, "SN"));
        assertEquals("a\\nb", MachineUploadLogFilter.param("SN=a%0Ab", "SN"));
    }

    /** Hands out the given bytes, then times out like a machine that stopped sending. */
    private static ServletInputStream stalling(byte[] data) {
        return new ServletInputStream() {
            private int pos;

            @Override
            public int read() throws IOException {
                if (pos < data.length) {
                    return data[pos++] & 0xff;
                }
                throw new SocketTimeoutException("Read timed out");
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                if (pos >= data.length) {
                    throw new SocketTimeoutException("Read timed out");
                }
                int n = Math.min(len, data.length - pos);
                System.arraycopy(data, pos, b, off, n);
                pos += n;
                return n;
            }

            @Override
            public boolean isFinished() {
                return false;
            }

            @Override
            public boolean isReady() {
                return true;
            }

            @Override
            public void setReadListener(ReadListener listener) {
            }
        };
    }

    @Test
    @DisplayName("a password in the start of an upload is not logged")
    void noSecrets() throws Exception {
        MockHttpServletRequest r = upload("/iclock/cdata.aspx", "SN=A");
        r.setContent("USER PIN=1\tName=A\tPasswd=4321\tCard=[0012]\n".getBytes(StandardCharsets.UTF_8));
        MachineUploadLogFilter.CountingRequest counted = new MachineUploadLogFilter.CountingRequest(r);
        counted.getInputStream().readAllBytes();
        String start = ((MachineUploadLogFilter.CountingStream) counted.getInputStream()).preview();
        assertFalse(start.contains("4321") || start.contains("0012"), start);
        assertTrue(start.contains("PIN=1"), start);
    }
}

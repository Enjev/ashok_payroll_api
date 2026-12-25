package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.service.attendance.push.DevicePushService;
import com.jeevantech.payroll.service.attendance.push.DevicePushService.Reply;
import com.jeevantech.payroll.service.attendance.push.PushRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Machine endpoint")
class DevicePushControllerTest {

    private DevicePushService service;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        service = mock(DevicePushService.class);
        mvc = MockMvcBuilders.standaloneSetup(new DevicePushController(service, new PushRateLimiter(1000))).build();
    }

    @Test
    @DisplayName("a GET to cdata is the settings request, answered as plain text")
    void handshake() throws Exception {
        when(service.handshake(eq("ABC1234567"), any(), isNull())).thenReturn(new Reply(200, "GET OPTION FROM: ABC1234567\n"));
        mvc.perform(get("/iclock/cdata").queryParam("SN", "ABC1234567").queryParam("options", "all"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andExpect(content().string("GET OPTION FROM: ABC1234567\n"));
    }

    @Test
    @DisplayName("a POST to cdata passes the table name and the raw body through")
    void upload() throws Exception {
        when(service.upload(eq("ABC1234567"), any(), eq("ATTLOG"), any())).thenReturn(new Reply(200, "OK"));
        String body = "1001\t2026-12-23 09:01:02\t0\t1\t0\n";
        mvc.perform(post("/iclock/cdata").queryParam("SN", "ABC1234567").queryParam("table", "ATTLOG")
                        .queryParam("Stamp", "1").contentType(MediaType.TEXT_PLAIN).content(body))
                .andExpect(status().isOk()).andExpect(content().string("OK"));
        verify(service).upload(eq("ABC1234567"), any(), eq("ATTLOG"), eq(body));
    }

    @Test
    @DisplayName("the same path works without the /iclock prefix, in case the proxy strips it")
    void prefixStripped() throws Exception {
        when(service.heartbeat(eq("ABC1234567"), any(), any())).thenReturn(new Reply(200, "OK"));
        mvc.perform(get("/getrequest").queryParam("SN", "ABC1234567")).andExpect(status().isOk());
        mvc.perform(get("/iclock/getrequest").queryParam("SN", "ABC1234567")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("firmware that adds .aspx to the path (X2008) is answered like any other")
    void aspxSuffix() throws Exception {
        when(service.handshake(eq("ABC1234567"), any(), any())).thenReturn(new Reply(200, "GET OPTION FROM: ABC1234567"));
        when(service.heartbeat(eq("ABC1234567"), any(), any())).thenReturn(new Reply(200, "OK"));
        mvc.perform(get("/iclock/cdata.aspx").queryParam("SN", "ABC1234567")).andExpect(status().isOk());
        mvc.perform(get("/iclock/getrequest.aspx").queryParam("SN", "ABC1234567")).andExpect(status().isOk());
        mvc.perform(get("/cdata.aspx").queryParam("SN", "ABC1234567")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("parameter names are matched in any letter case, and values are decoded")
    void queryParsing() throws Exception {
        when(service.heartbeat(any(), any(), any())).thenReturn(new Reply(200, "OK"));
        mvc.perform(get(java.net.URI.create("/iclock/getrequest?sn=ABC1234567&info=Ver%206.60%2C12%2C3"))).andExpect(status().isOk());
        verify(service).heartbeat(eq("ABC1234567"), any(), eq("Ver 6.60,12,3"));
    }

    @Test
    @DisplayName("a refusal from the service reaches the machine unchanged, so it keeps its punches")
    void refusal() throws Exception {
        when(service.upload(any(), any(), any(), any())).thenReturn(new Reply(403, "NOT APPROVED"));
        mvc.perform(post("/iclock/cdata").queryParam("SN", "ABC1234567").queryParam("table", "ATTLOG").content("x"))
                .andExpect(status().isForbidden()).andExpect(content().string("NOT APPROVED"));
    }

    @Test
    @DisplayName("a request with no serial number is a bad request")
    void noSerial() throws Exception {
        mvc.perform(get("/iclock/cdata")).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("a serial the service rejects as malformed is a bad request, not a server error")
    void malformedSerial() throws Exception {
        when(service.handshake(any(), any(), any())).thenThrow(new IllegalArgumentException("Invalid serial number"));
        mvc.perform(get("/iclock/cdata").queryParam("SN", "bad serial")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("a fault inside is reported as a server error, so the machine tries again later")
    void fault() throws Exception {
        when(service.heartbeat(any(), any(), any())).thenThrow(new IllegalStateException("db down"));
        mvc.perform(get("/iclock/getrequest").queryParam("SN", "ABC1234567")).andExpect(status().isInternalServerError());
    }

    @Test
    @DisplayName("an address over its request ceiling is told to slow down")
    void rateLimited() throws Exception {
        MockMvc strict = MockMvcBuilders.standaloneSetup(new DevicePushController(service, new PushRateLimiter(2))).build();
        when(service.heartbeat(any(), any(), any())).thenReturn(new Reply(200, "OK"));
        strict.perform(get("/iclock/getrequest").queryParam("SN", "ABC1234567")).andExpect(status().isOk());
        strict.perform(get("/iclock/getrequest").queryParam("SN", "ABC1234567")).andExpect(status().isOk());
        strict.perform(get("/iclock/getrequest").queryParam("SN", "ABC1234567")).andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("ping needs no serial and records nothing")
    void ping() throws Exception {
        mvc.perform(get("/iclock/ping")).andExpect(status().isOk()).andExpect(content().string("OK"));
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("query parsing keeps the first value and tolerates junk")
    void parseQuery() {
        var q = DevicePushController.parseQuery("SN=A&sn=B&x&y=%ZZ&table=ATTLOG");
        assertEquals("A", q.get("SN"));
        assertEquals("", q.get("X"));
        assertEquals("%ZZ", q.get("Y"));
        assertEquals("ATTLOG", q.get("TABLE"));
    }
}

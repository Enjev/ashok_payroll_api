package com.jeevantech.payroll.util;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class ClientIpTest {

    private static String resolve(String remote, String header) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remote);
        if (header != null) {
            request.addHeader("CF-Connecting-IP", header);
        }
        return ClientIp.of(request);
    }

    @Test
    void takesTheCallersAddressWhenTheRequestCameThroughCloudflare() {
        assertThat(resolve("172.71.152.62", "49.37.10.5")).isEqualTo("49.37.10.5");
        assertThat(resolve("104.22.222.10", "2401:4900:1c0:1::5")).isEqualTo("2401:4900:1c0:1::5");
    }

    @Test
    void ignoresTheHeaderFromAnyoneElse() {
        assertThat(resolve("66.116.235.77", "49.37.10.5")).isEqualTo("66.116.235.77");
    }

    @Test
    void keepsTheConnectionAddressWhenTheHeaderIsMissingOrNotAnAddress() {
        assertThat(resolve("172.71.152.62", null)).isEqualTo("172.71.152.62");
        assertThat(resolve("172.71.152.62", "not an address")).isEqualTo("172.71.152.62");
    }
}

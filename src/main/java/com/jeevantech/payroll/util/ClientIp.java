package com.jeevantech.payroll.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.web.util.matcher.IpAddressMatcher;

import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The address of the person calling, when the site sits behind Cloudflare.
 *
 * <p>Behind Cloudflare, {@code getRemoteAddr()} is a Cloudflare edge server, shared by many
 * unrelated users. Cloudflare passes the real address in {@code CF-Connecting-IP}. That header is
 * believed only when the request really came from Cloudflare: anyone reaching the server directly
 * could type any address into it.</p>
 */
public final class ClientIp {

    private static final Pattern ADDRESS = Pattern.compile("[0-9a-fA-F:.]{3,45}");

    /** https://www.cloudflare.com/ips-v4 and /ips-v6 */
    private static final List<IpAddressMatcher> CLOUDFLARE = Stream.of(
            "173.245.48.0/20", "103.21.244.0/22", "103.22.200.0/22", "103.31.4.0/22",
            "141.101.64.0/18", "108.162.192.0/18", "190.93.240.0/20", "188.114.96.0/20",
            "197.234.240.0/22", "198.41.128.0/17", "162.158.0.0/15", "104.16.0.0/13",
            "104.24.0.0/14", "172.64.0.0/13", "131.0.72.0/22",
            "2400:cb00::/32", "2606:4700::/32", "2803:f800::/32", "2405:b500::/32",
            "2405:8100::/32", "2a06:98c0::/29", "2c0f:f248::/32")
            .map(IpAddressMatcher::new).toList();

    private ClientIp() {
    }

    public static String of(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        String forwarded = request.getHeader("CF-Connecting-IP");
        if (forwarded == null || !ADDRESS.matcher(forwarded.trim()).matches() || !isCloudflare(remote)) {
            return remote;
        }
        return forwarded.trim();
    }

    private static boolean isCloudflare(String address) {
        return address != null && ADDRESS.matcher(address).matches()
                && CLOUDFLARE.stream().anyMatch(range -> range.matches(address));
    }
}

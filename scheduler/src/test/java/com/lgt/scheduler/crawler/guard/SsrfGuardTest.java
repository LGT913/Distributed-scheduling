package com.lgt.scheduler.crawler.guard;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetAddress;
import java.net.UnknownHostException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 保留网段判断单测，不启动 Spring 上下文。
 *
 * @author lgt
 */
class SsrfGuardTest {

    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1", "10.1.2.3", "192.168.1.1", "169.254.169.254",
            "100.100.100.200", "0.0.0.0", "198.18.0.1", "192.0.0.1", "fc00::1", "fd12:3456::1"})
    void reservedShouldBeBlocked(String ip) throws UnknownHostException {
        assertTrue(SsrfGuard.isReserved(InetAddress.getByName(ip)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"8.8.8.8", "1.1.1.1", "93.184.216.34", "2606:4700::1111"})
    void publicShouldPass(String ip) throws UnknownHostException {
        assertFalse(SsrfGuard.isReserved(InetAddress.getByName(ip)));
    }
}

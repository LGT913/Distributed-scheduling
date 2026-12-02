package com.lgt.scheduler.crawler.guard;

import com.lgt.scheduler.config.CrawlProperties;
import com.lgt.scheduler.crawler.CrawlException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Locale;

/**
 * SSRF 目标校验：协议与端口白名单、解析后地址保留网段判断。
 * 每一跳重定向都必须重新调用 validate。
 *
 * @author lgt
 */
@Component
@RequiredArgsConstructor
public class SsrfGuard {

    private static final int IPV4_LENGTH = 4;
    private static final int BYTE_MASK = 0xFF;
    private static final int CGNAT_FIRST = 100;
    private static final int CGNAT_MIN_SECOND = 64;
    private static final int CGNAT_MAX_SECOND = 127;
    private static final int BENCHMARK_FIRST = 198;
    private static final int BENCHMARK_MIN_SECOND = 18;
    private static final int BENCHMARK_MAX_SECOND = 19;
    private static final int TEST_NET_FIRST = 192;
    private static final int ZERO_SECOND = 0;
    private static final int IPV6_ULA_MASK = 0xFE;
    private static final int IPV6_ULA_PREFIX = 0xFC;
    private static final int PORT_UNSPECIFIED = -1;
    private static final int DEFAULT_HTTP_PORT = 80;
    private static final int DEFAULT_HTTPS_PORT = 443;
    private static final String SCHEME_HTTPS = "https";

    private final CrawlProperties crawlProperties;

    /**
     * 校验目标是否允许抓取。内网开关打开时跳过地址段判断，仅校验协议与端口。
     */
    public void validate(URI uri) {
        validateSchemeAndPort(uri);
        if (crawlProperties.isAllowPrivateAddress()) {
            return;
        }
        String host = hostOf(uri);
        try {
            for (InetAddress address : InetAddress.getAllByName(host)) {
                if (isReserved(address)) {
                    throw new CrawlException(false, "PRIVATE_ADDRESS", "禁止访问内网地址: " + host);
                }
            }
        } catch (UnknownHostException e) {
            throw new CrawlException(true, "DNS_FAILED", "域名解析失败: " + host);
        }
    }

    /**
     * 保留地址判断：回环、私网、链路本地、任意地址、CGNAT、基准测试段、IPv6 ULA。
     */
    static boolean isReserved(InetAddress address) {
        if (address.isLoopbackAddress() || address.isSiteLocalAddress()
                || address.isLinkLocalAddress() || address.isAnyLocalAddress()) {
            return true;
        }
        byte[] raw = address.getAddress();
        if (raw.length == IPV4_LENGTH) {
            int first = raw[0] & BYTE_MASK;
            int second = raw[1] & BYTE_MASK;
            return first == 0
                    || (first == CGNAT_FIRST && second >= CGNAT_MIN_SECOND && second <= CGNAT_MAX_SECOND)
                    || (first == BENCHMARK_FIRST
                    && (second == BENCHMARK_MIN_SECOND || second == BENCHMARK_MAX_SECOND))
                    || (first == TEST_NET_FIRST && second == ZERO_SECOND);
        }
        return (raw[0] & IPV6_ULA_MASK) == IPV6_ULA_PREFIX;
    }

    private void validateSchemeAndPort(URI uri) {
        String scheme = uri.getScheme();
        if (!StringUtils.hasText(scheme)
                || !crawlProperties.getAllowedSchemes().contains(scheme.toLowerCase(Locale.ROOT))) {
            throw new CrawlException(false, "SCHEME_NOT_ALLOWED", "协议不允许: " + scheme);
        }
        int port = uri.getPort();
        int effectivePort = port != PORT_UNSPECIFIED ? port
                : (SCHEME_HTTPS.equalsIgnoreCase(scheme) ? DEFAULT_HTTPS_PORT : DEFAULT_HTTP_PORT);
        if (!crawlProperties.getAllowedPorts().contains(effectivePort)) {
            throw new CrawlException(false, "PORT_NOT_ALLOWED", "端口不允许: " + effectivePort);
        }
    }

    private String hostOf(URI uri) {
        String host = uri.getHost();
        if (!StringUtils.hasText(host)) {
            throw new CrawlException(false, "BAD_URL", "URL 缺少主机名");
        }
        // URI 对 IPv6 字面量保留方括号，解析前必须去掉，否则一定 DNS 失败
        return host.startsWith("[") ? host.substring(1, host.length() - 1) : host;
    }
}

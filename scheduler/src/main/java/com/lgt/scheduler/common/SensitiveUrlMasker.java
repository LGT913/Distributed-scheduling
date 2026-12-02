package com.lgt.scheduler.common;

import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * SensitiveUrlMasker
 *
 * @author lgt
 */
public final class SensitiveUrlMasker {

    private static final Set<String> SENSITIVE_KEYS =
            Set.of("token", "key", "password", "secret", "sign", "authorization");
    private static final String MASK = "***";

    private SensitiveUrlMasker() {
    }

    public static String mask(String url) {
        if (!StringUtils.hasText(url)) {
            return url;
        }
        int queryStart = url.indexOf('?');
        if (queryStart < 0) {
            return url;
        }
        String query = Arrays.stream(url.substring(queryStart + 1).split("&"))
                .map(SensitiveUrlMasker::maskPair)
                .collect(Collectors.joining("&"));
        return url.substring(0, queryStart + 1) + query;
    }

    private static String maskPair(String pair) {
        int equals = pair.indexOf('=');
        if (equals <= 0) {
            return pair;
        }
        String key = pair.substring(0, equals).toLowerCase(Locale.ROOT);
        boolean sensitive = SENSITIVE_KEYS.stream().anyMatch(key::contains);
        return sensitive ? pair.substring(0, equals + 1) + MASK : pair;
    }
}
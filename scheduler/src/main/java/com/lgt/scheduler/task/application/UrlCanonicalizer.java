package com.lgt.scheduler.task.application;

import com.lgt.scheduler.common.BizException;
import com.lgt.scheduler.common.ErrorCode;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/**
 * URL 规范化：统一 scheme/host 大小写、去默认端口、折叠路径、忽略 fragment；
 * 查询参数保留原样，避免误删影响资源内容的参数。
 *
 * @author lgt
 */
@Component
public class UrlCanonicalizer {

    private static final int MAX_URL_LENGTH = 2048;
    private static final int PORT_UNSPECIFIED = -1;
    private static final int DEFAULT_HTTP_PORT = 80;
    private static final int DEFAULT_HTTPS_PORT = 443;
    private static final String SCHEME_HTTP = "http";
    private static final String SCHEME_HTTPS = "https";
    private static final String PATH_SEPARATOR = "/";
    private static final String ROOT_PATH = "/";
    private static final String DUPLICATE_SLASH_REGEX = "/{2,}";
    private static final String SHA_256 = "SHA-256";

    public String canonicalize(String rawUrl) {
        if (!StringUtils.hasText(rawUrl)) {
            throw new BizException(ErrorCode.INVALID_URL, "URL 不能为空");
        }
        String trimmed = rawUrl.trim();
        if (trimmed.length() > MAX_URL_LENGTH) {
            throw new BizException(ErrorCode.INVALID_URL, "URL 超过 " + MAX_URL_LENGTH + " 字符");
        }

        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException e) {
            throw new BizException(ErrorCode.INVALID_URL, "URL 语法错误: " + trimmed);
        }

        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!SCHEME_HTTP.equals(scheme) && !SCHEME_HTTPS.equals(scheme)) {
            throw new BizException(ErrorCode.INVALID_URL, "仅支持 http/https: " + trimmed);
        }

        String host = uri.getHost();
        if (!StringUtils.hasText(host)) {
            throw new BizException(ErrorCode.INVALID_URL, "URL 缺少主机名: " + trimmed);
        }
        host = host.toLowerCase(Locale.ROOT);

        int port = uri.getPort();
        boolean isDefaultPort = port == PORT_UNSPECIFIED
                || (SCHEME_HTTP.equals(scheme) && port == DEFAULT_HTTP_PORT)
                || (SCHEME_HTTPS.equals(scheme) && port == DEFAULT_HTTPS_PORT);

        StringBuilder builder = new StringBuilder(scheme).append("://").append(host);
        if (!isDefaultPort) {
            builder.append(':').append(port);
        }

        String path = uri.getPath();
        builder.append(StringUtils.hasText(path) ? normalizePath(path) : ROOT_PATH);

        String query = uri.getRawQuery();
        if (StringUtils.hasText(query)) {
            builder.append('?').append(query);
        }
        return builder.toString();
    }

    public String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance(SHA_256);
            byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    public String domainOf(String canonicalUrl) {
        return URI.create(canonicalUrl).getHost();
    }

    private String normalizePath(String path) {
        String normalized = path.replaceAll(DUPLICATE_SLASH_REGEX, PATH_SEPARATOR);
        if (normalized.length() > 1 && normalized.endsWith(PATH_SEPARATOR)) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }
}
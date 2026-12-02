package com.lgt.scheduler.crawler.client;

import com.lgt.scheduler.common.SensitiveUrlMasker;
import com.lgt.scheduler.config.CrawlProperties;
import com.lgt.scheduler.crawler.CrawlException;
import com.lgt.scheduler.crawler.CrawledPage;
import com.lgt.scheduler.crawler.guard.SsrfGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.net.URI;
import java.util.Locale;
import java.util.Set;

/**
 * Jsoup 抓取实现：
 * 1) 关闭自动跳转，手动逐跳校验（防 SSRF：每一跳都重新校验 scheme/port/内网地址）；
 * 2) 限制超时与响应体大小，只解析 text/html；
 * 3) 不下载图片、脚本、附件，正文截断到配置长度。
 * 注：Jsoup 只有统一 timeout，connectTimeout 预留给 Day2 的 OkHttp 客户端。
 *
 * @author lgt
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JsoupCrawler {

    private static final Set<Integer> REDIRECT_STATUS = Set.of(301, 302, 303, 307, 308);
    private static final int HTTP_ERROR_STATUS = 400;
    private static final int HTTP_TOO_MANY_REQUESTS = 429;
    private static final int HTTP_SERVER_ERROR_STATUS = 500;
    private static final int TITLE_MAX_LENGTH = 512;
    private static final String HTML_CONTENT_TYPE = "html";
    private static final String HEADER_LOCATION = "Location";

    private final CrawlProperties crawlProperties;
    private final SsrfGuard ssrfGuard;

    public CrawledPage fetch(String url) {
        URI current;
        try {
            current = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw new CrawlException(false, "BAD_URL", "URL 无法解析: " + url);
        }

        for (int hop = 0; hop <= crawlProperties.getMaxRedirects(); hop++) {
            ssrfGuard.validate(current);
            Connection.Response response = execute(current.toString());
            int status = response.statusCode();

            if (REDIRECT_STATUS.contains(status)) {
                String location = response.header(HEADER_LOCATION);
                if (!StringUtils.hasText(location)) {
                    throw new CrawlException(false, "BAD_REDIRECT", "重定向响应缺少 Location");
                }
                try {
                    current = current.resolve(location);
                } catch (IllegalArgumentException e) {
                    throw new CrawlException(false, "BAD_REDIRECT", "重定向地址非法: " + location);
                }
                log.debug("跟随重定向 status={} -> {}", status, SensitiveUrlMasker.mask(current.toString()));
                continue;
            }

            if (status >= HTTP_ERROR_STATUS) {
                // 429 与 5xx 视为暂时性失败，其余 4xx 为永久失败
                boolean retryable = status == HTTP_TOO_MANY_REQUESTS || status >= HTTP_SERVER_ERROR_STATUS;
                throw new CrawlException(retryable, "HTTP_" + status, "HTTP 状态码 " + status);
            }
            return toPage(response, status);
        }
        throw new CrawlException(false, "TOO_MANY_REDIRECTS",
                "重定向次数超过 " + crawlProperties.getMaxRedirects());
    }

    private Connection.Response execute(String url) {
        try {
            return Jsoup.connect(url)
                    .userAgent(crawlProperties.getUserAgent())
                    .timeout(crawlProperties.getReadTimeout())
                    .followRedirects(false)
                    .ignoreHttpErrors(true)
                    .ignoreContentType(true)
                    .maxBodySize(crawlProperties.getMaxBodyBytes())
                    .execute();
        } catch (IOException e) {
            throw new CrawlException(true, "IO_ERROR", "请求失败: " + e.getMessage());
        } catch (IllegalArgumentException e) {
            throw new CrawlException(false, "BAD_URL", "URL 不合法: " + e.getMessage());
        }
    }

    private CrawledPage toPage(Connection.Response response, int status) {
        String contentType = response.contentType();
        String title = null;
        String text = null;
        try {
            if (contentType != null && contentType.toLowerCase(Locale.ROOT).contains(HTML_CONTENT_TYPE)) {
                Document document = response.parse();
                title = truncate(document.title(), TITLE_MAX_LENGTH);
                String bodyText = document.body() == null ? "" : document.body().text();
                text = truncate(bodyText, crawlProperties.getMaxTextLength());
            }
        } catch (IOException e) {
            throw new CrawlException(true, "PARSE_ERROR", "响应体解析失败: " + e.getMessage());
        }
        return new CrawledPage(response.url().toString(), status, contentType, title, text);
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
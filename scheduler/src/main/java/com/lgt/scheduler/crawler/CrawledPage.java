package com.lgt.scheduler.crawler;

/**
 * 抓取结果值对象，不携带 Jsoup 类型，便于上层存储与测试。
 *
 * @author lgt
 */
public record CrawledPage(
        String finalUrl,
        int httpStatus,
        String contentType,
        String title,
        String text) {
}
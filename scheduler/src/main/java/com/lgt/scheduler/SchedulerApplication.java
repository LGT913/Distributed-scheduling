package com.lgt.scheduler;

import org.apache.ibatis.annotations.Mapper;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 分布式爬虫调度引擎启动类。
 *
 * @author lgt
 */
@EnableScheduling
@SpringBootApplication
@MapperScan(basePackages = "com.lgt.scheduler", annotationClass = Mapper.class)
public class SchedulerApplication {

    public static void main(String[] args) {
        SpringApplication.run(SchedulerApplication.class, args);
    }

}

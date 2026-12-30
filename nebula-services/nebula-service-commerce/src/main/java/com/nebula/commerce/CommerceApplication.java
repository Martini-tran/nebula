package com.nebula.commerce;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;

/**
 * 电商带货视频独立服务启动类
 *
 * <p>配置名固定为 {@code nebula-commerce}，支持被 {@code nebula-service-all} 聚合启动时与其它服务隔离。</p>
 */
@SpringBootApplication
@MapperScan("com.nebula.commerce.mapper")
public class CommerceApplication {

    /** 配置名，供 {@code nebula-service-all} 聚合启动时复用。 */
    public static final String CONFIG_NAME = "nebula-commerce";

    public static void main(String[] args) {
        new SpringApplicationBuilder(CommerceApplication.class)
                .properties("spring.config.name=" + CONFIG_NAME)
                .run(args);
    }
}

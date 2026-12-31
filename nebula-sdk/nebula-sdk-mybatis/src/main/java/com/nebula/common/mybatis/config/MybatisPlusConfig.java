package com.nebula.common.mybatis.config;

import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.BlockAttackInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import java.util.Properties;
import org.apache.ibatis.mapping.DatabaseIdProvider;
import org.apache.ibatis.mapping.VendorDatabaseIdProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 核心配置
 * - 分页插件（不绑定固定 DbType，自动按当前 JDBC 连接识别 MySQL / PostgreSQL）
 * - 防全表 update / delete（无 WHERE 时拦截）
 * - 多数据库 databaseIdProvider（Mapper XML 可按需使用 databaseId="mysql" / "postgresql"）
 *
 * @author nebula
 */
@Configuration
public class MybatisPlusConfig {

    /**
     * 配置MyBatis-Plus拦截器
     * 创建并配置MyBatis-Plus的核心拦截器，包含自动方言分页和安全防护功能
     *
     * @return 配置好的MyBatis-Plus拦截器实例
     */
    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();

        // 不指定固定 DbType，运行期自动根据 DataSource 识别 MySQL / PostgreSQL 分页方言
        PaginationInnerInterceptor pagination = new PaginationInnerInterceptor();
        pagination.setMaxLimit(500L);
        pagination.setOverflow(false);
        interceptor.addInnerInterceptor(pagination);

        // 防全表更新或删除操作（无 WHERE 条件时拦截）
        interceptor.addInnerInterceptor(new BlockAttackInnerInterceptor());

        return interceptor;
    }

    /**
     * 注册多数据库厂商标识提供者，便于在同一个 Mapper XML 中按需区分 MySQL / PostgreSQL 方言 SQL
     */
    @Bean
    public DatabaseIdProvider databaseIdProvider() {
        VendorDatabaseIdProvider provider = new VendorDatabaseIdProvider();
        Properties properties = new Properties();
        properties.setProperty("MySQL", "mysql");
        properties.setProperty("PostgreSQL", "postgresql");
        provider.setProperties(properties);
        return provider;
    }
}

package com.feijimiao.xianyuassistant.config;

import org.apache.ibatis.datasource.pooled.PooledDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;

/**
 * 回归：旧版本数据库（缺 V3_25 的 delivered_time / V3_26 的 lease_token）启动时，
 * DatabaseConfig 直接执行 schema.sql 不应因“新索引引用了尚未迁移的列”而启动失败。
 *
 * <p>历史缺陷：schema.sql 里的 CREATE INDEX idx_kami_item_pending 引用了 delivered_time，
 * 而该列要等后续 SchemaMigrator 才添加，旧库升级会卡在 “no such column: delivered_time”。</p>
 */
class DatabaseConfigLegacyUpgradeTest {

    @TempDir
    Path tempDir;

    private DataSource beanDataSource;
    private PooledDataSource listenerDataSource;

    @AfterEach
    void tearDown() {
        if (listenerDataSource != null) {
            listenerDataSource.forceCloseAll();
        }
    }

    @Test
    void 旧库缺迁移列时schema初始化不失败且随后迁移能补齐() throws Exception {
        Path dbFile = tempDir.resolve("legacy-upgrade.db");
        String jdbcUrl = "jdbc:sqlite:" + dbFile.toAbsolutePath();

        // 1. 先用当前代码建出一个“全新库”并完成全部迁移，再把它回退成旧版本状态
        DatabaseConfig config = new DatabaseConfig();
        ReflectionTestUtils.setField(config, "databaseUrl", jdbcUrl);
        beanDataSource = config.dataSource();

        listenerDataSource = new PooledDataSource();
        listenerDataSource.setDriver("org.sqlite.JDBC");
        listenerDataSource.setUrl(jdbcUrl + "?foreign_keys=on");
        runListener();

        try (Connection conn = beanDataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("DROP INDEX IF EXISTS idx_kami_item_pending");
            stmt.execute("DROP INDEX IF EXISTS idx_auto_delivery_config_template");
            stmt.execute("ALTER TABLE xianyu_kami_item DROP COLUMN delivered_time");
            stmt.execute("ALTER TABLE job_definition DROP COLUMN lease_token");
            stmt.execute("ALTER TABLE xianyu_goods_auto_delivery_config DROP COLUMN delivery_template_id");
            stmt.execute("DELETE FROM schema_version WHERE version IN ('3_25','3_26','3_27')");
        }
        assertColumnMissing(beanDataSource, "xianyu_kami_item", "delivered_time");
        assertColumnMissing(beanDataSource, "job_definition", "lease_token");

        // 2. 模拟旧库再次启动：schema.sql 不能抛异常
        DatabaseConfig restartConfig = new DatabaseConfig();
        ReflectionTestUtils.setField(restartConfig, "databaseUrl", jdbcUrl);
        assertThatCode(restartConfig::dataSource)
                .as("旧库升级时 schema.sql 应先跳过依赖未迁移列的索引，而不是让应用启动失败")
                .doesNotThrowAnyException();

        // 3. 随后正常执行 DatabaseInitListener（内部跑 SchemaMigrator）把列/索引补齐
        assertThatCode(this::runListener).doesNotThrowAnyException();

        assertColumnPresent(listenerDataSource, "xianyu_kami_item", "delivered_time");
        assertColumnPresent(listenerDataSource, "job_definition", "lease_token");
        assertColumnPresent(listenerDataSource, "xianyu_goods_auto_delivery_config", "delivery_template_id");
        assertIndexPresent(listenerDataSource, "idx_kami_item_pending");
        assertSchemaVersionRecorded(listenerDataSource, "3_25");
        assertSchemaVersionRecorded(listenerDataSource, "3_26");
        assertSchemaVersionRecorded(listenerDataSource, "3_27");
    }

    private void runListener() {
        SchemaMigrator schemaMigrator = new SchemaMigrator();
        ReflectionTestUtils.setField(schemaMigrator, "dataSource", listenerDataSource);

        DatabaseInitListener listener = new DatabaseInitListener();
        ReflectionTestUtils.setField(listener, "dataSource", listenerDataSource);
        ReflectionTestUtils.setField(listener, "schemaParser", new SqlSchemaParser());
        ReflectionTestUtils.setField(listener, "schemaMigrator", schemaMigrator);
        ReflectionTestUtils.setField(listener, "environment", new MockEnvironment());
        listener.onApplicationEvent(mock(ApplicationReadyEvent.class));
    }

    private void assertColumnMissing(DataSource ds, String table, String column) throws Exception {
        assertThat(columnExists(ds, table, column)).isFalse();
    }

    private void assertColumnPresent(DataSource ds, String table, String column) throws Exception {
        assertThat(columnExists(ds, table, column)).as(table + "." + column).isTrue();
    }

    private boolean columnExists(DataSource ds, String table, String column) throws Exception {
        try (Connection conn = ds.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (rs.next()) {
                if (column.equalsIgnoreCase(rs.getString("name"))) {
                    return true;
                }
            }
        }
        return false;
    }

    private void assertIndexPresent(DataSource ds, String indexName) throws Exception {
        assertThat(objectExists(ds, "index", indexName)).as("index " + indexName).isTrue();
    }

    private void assertSchemaVersionRecorded(DataSource ds, String version) throws Exception {
        try (Connection conn = ds.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(
                     "SELECT COUNT(*) FROM schema_version WHERE version = '" + version + "'")) {
            rs.next();
            assertThat(rs.getInt(1)).as("schema_version " + version).isEqualTo(1);
        }
    }

    private boolean objectExists(DataSource ds, String type, String name) throws Exception {
        try (Connection conn = ds.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(
                     "SELECT COUNT(*) FROM sqlite_master WHERE type = '" + type
                             + "' AND name = '" + name + "'")) {
            rs.next();
            return rs.getInt(1) > 0;
        }
    }
}

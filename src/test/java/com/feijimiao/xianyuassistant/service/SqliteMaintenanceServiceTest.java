package com.feijimiao.xianyuassistant.service;

import com.feijimiao.xianyuassistant.monitor.AlertService;
import org.apache.ibatis.datasource.pooled.PooledDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class SqliteMaintenanceServiceTest {

    @TempDir
    Path tempDir;

    private PooledDataSource dataSource;
    private AlertService alertService;

    @AfterEach
    void tearDown() {
        if (dataSource != null) {
            dataSource.forceCloseAll();
        }
    }

    private PooledDataSource openDb(String name) {
        dataSource = new PooledDataSource("org.sqlite.JDBC", "jdbc:sqlite:" + tempDir.resolve(name), "", "");
        alertService = mock(AlertService.class);
        return dataSource;
    }

    private long freelistCount() throws Exception {
        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("PRAGMA freelist_count")) {
            return rs.next() ? rs.getLong(1) : 0;
        }
    }

    private void createFragmentedTable() throws Exception {
        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement()) {
            st.execute("CREATE TABLE t (id INTEGER PRIMARY KEY, payload BLOB)");
            st.execute("PRAGMA journal_mode=MEMORY");
        }
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("INSERT INTO t(id, payload) VALUES (?, ?)")) {
            byte[] payload = new byte[64 * 1024];
            for (int i = 0; i < 120; i++) {
                ps.setInt(1, i);
                ps.setBytes(2, payload);
                ps.addBatch();
            }
            ps.executeBatch();
        }
        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement()) {
            st.execute("DELETE FROM t");
        }
    }

    @Test
    void vacuumsWhenFreePagesExceedThresholdAndRatio() throws Exception {
        openDb("vacuum.db");
        createFragmentedTable();
        long freeBefore = freelistCount();
        assertThat(freeBefore).isGreaterThan(20);

        SqliteMaintenanceService service = new SqliteMaintenanceService(dataSource, alertService, true, 0, 0.1, 0);
        SqliteMaintenanceService.MaintenanceResult result = service.runMaintenance();

        assertThat(result.completed()).isTrue();
        assertThat(result.vacuumed()).isTrue();
        assertThat(result.freeBytes()).isPositive();
        assertThat(freelistCount()).isLessThan(freeBefore);
        assertThat(service.getLastResult().vacuumed()).isTrue();
    }

    @Test
    void skipsVacuumWhenThresholdNotMet() throws Exception {
        openDb("no-vacuum.db");
        createFragmentedTable();
        long freeBefore = freelistCount();

        SqliteMaintenanceService service = new SqliteMaintenanceService(dataSource, alertService, true, 10_000, 0.9, 0);
        SqliteMaintenanceService.MaintenanceResult result = service.runMaintenance();

        assertThat(result.completed()).isTrue();
        assertThat(result.vacuumed()).isFalse();
        assertThat(freelistCount()).isEqualTo(freeBefore);
        verify(alertService, never()).alert(any(), any(), any(), any(), any());
    }

    @Test
    void alertsWhenDiskSpaceIsLow() throws Exception {
        openDb("disk-low.db");
        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement()) {
            st.execute("CREATE TABLE t (id INTEGER)");
        }
        // 阈值 1 PB：任何真实磁盘都低于它，必然触发告警
        SqliteMaintenanceService service = new SqliteMaintenanceService(
                dataSource, alertService, true, Long.MAX_VALUE / (1024 * 1024), 1.0, 1024L * 1024 * 1024 * 1024);
        SqliteMaintenanceService.MaintenanceResult result = service.runMaintenance();

        assertThat(result.completed()).isTrue();
        assertThat(result.diskLow()).isTrue();
        assertThat(result.vacuumed()).isFalse();
        verify(alertService).alert(eq("sqlite_disk_low"), any(), any(), eq("WARNING"), isNull());
    }

    @Test
    void skippedWhenDisabled() {
        openDb("disabled.db");
        SqliteMaintenanceService service = new SqliteMaintenanceService(dataSource, alertService, false, 0, 0.1, 0);
        SqliteMaintenanceService.MaintenanceResult result = service.runMaintenance();

        assertThat(result.completed()).isFalse();
        assertThat(result.status()).isEqualTo("SKIPPED");
        verify(alertService, never()).alert(any(), any(), any(), any(), any());
    }
}

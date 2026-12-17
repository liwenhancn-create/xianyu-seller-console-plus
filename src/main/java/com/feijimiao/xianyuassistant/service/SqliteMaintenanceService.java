package com.feijimiao.xianyuassistant.service;

import com.feijimiao.xianyuassistant.monitor.AlertService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.io.File;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * SQLite 日常保养：WAL 截断检查点、按空闲页比例触发 VACUUM、磁盘空间告警。
 *
 * <p>长期运行的 SQLite 库会持续增长：WAL 文件只增不减、删除数据的空闲页不归还给文件系统，
 * 磁盘写满或 WAL 过大时应用会直接写入失败。这里每天在低峰期（默认 04:40）做一次
 * {@code wal_checkpoint(TRUNCATE)} 和条件 {@code VACUUM}，并在剩余磁盘低于阈值时发出告警。</p>
 *
 * <p>VACUUM 会锁库并需要与库文件大小相当的临时空间，因此只在空闲页字节数与比例同时超过
 * 阈值时才执行；失败只记录告警日志，不中断任何业务线程。</p>
 */
@Slf4j
@Service
public class SqliteMaintenanceService {

    private static final String SQLITE_PREFIX = "jdbc:sqlite:";

    private final DataSource dataSource;
    private final AlertService alertService;
    private final boolean enabled;
    private final long vacuumMinFreeBytes;
    private final double vacuumMinFreeRatio;
    private final long diskWarnFreeBytes;
    private final AtomicBoolean running = new AtomicBoolean();

    private volatile MaintenanceResult lastResult;

    public SqliteMaintenanceService(
            DataSource dataSource,
            AlertService alertService,
            @Value("${app.sqlite.maintenance.enabled:true}") boolean enabled,
            @Value("${app.sqlite.maintenance.vacuum-min-free-mb:64}") long vacuumMinFreeMb,
            @Value("${app.sqlite.maintenance.vacuum-min-free-ratio:0.25}") double vacuumMinFreeRatio,
            @Value("${app.sqlite.maintenance.disk-warn-free-mb:1024}") long diskWarnFreeMb) {
        this.dataSource = dataSource;
        this.alertService = alertService;
        this.enabled = enabled;
        this.vacuumMinFreeBytes = Math.max(0L, vacuumMinFreeMb) * 1024L * 1024L;
        this.vacuumMinFreeRatio = Math.max(0d, Math.min(1d, vacuumMinFreeRatio));
        this.diskWarnFreeBytes = Math.max(0L, diskWarnFreeMb) * 1024L * 1024L;
    }

    @Scheduled(cron = "${app.sqlite.maintenance.cron:0 40 4 * * *}")
    public void scheduledMaintenance() {
        runMaintenance();
    }

    /** 执行一次保养；返回本次结果，供启动自检与测试断言使用。 */
    public MaintenanceResult runMaintenance() {
        if (!enabled) {
            return record(MaintenanceResult.skipped("SQLite 保养已关闭"));
        }
        if (!running.compareAndSet(false, true)) {
            return MaintenanceResult.skipped("上一次保养尚未结束");
        }
        try {
            return record(execute());
        } catch (Exception e) {
            log.warn("SQLite 保养执行失败（不影响业务）: {}", e.getMessage(), e);
            return record(MaintenanceResult.failed(e.getMessage()));
        } finally {
            running.set(false);
        }
    }

    public MaintenanceResult getLastResult() {
        return lastResult;
    }

    private MaintenanceResult record(MaintenanceResult result) {
        this.lastResult = result;
        return result;
    }

    private MaintenanceResult execute() throws Exception {
        Path dbFile = resolveDatabaseFile();
        if (dbFile == null || !Files.exists(dbFile)) {
            return MaintenanceResult.skipped("未找到磁盘数据库文件（可能是内存库）");
        }

        long walPagesBefore = -1;
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            // 1. WAL 截断检查点：把 WAL 内容写回主库并把 WAL 文件缩回 0 字节
            try (ResultSet rs = statement.executeQuery("PRAGMA wal_checkpoint(TRUNCATE)")) {
                if (rs.next()) {
                    walPagesBefore = rs.getLong(3);
                }
            } catch (Exception e) {
                log.debug("wal_checkpoint(TRUNCATE) 未执行（可能是非 WAL 模式）: {}", e.getMessage());
            }

            // 2. 磁盘空间检查：剩余不足时告警，但继续做保养
            long[] disk = diskFreeAndTotal(dbFile);
            boolean diskLow = diskWarnFreeBytes > 0 && disk[0] < diskWarnFreeBytes;
            if (diskLow) {
                String message = String.format(Locale.ROOT,
                        "SQLite 数据目录剩余磁盘 %.1f GB（阈值 %.1f GB），路径：%s",
                        disk[0] / 1073741824d, diskWarnFreeBytes / 1073741824d, dbFile.getParent());
                log.warn(message);
                try {
                    alertService.alert("sqlite_disk_low", "磁盘空间不足", message, "WARNING", null);
                } catch (Exception e) {
                    log.warn("磁盘空间告警发送失败: {}", e.getMessage());
                }
            }

            // 3. 空闲页统计，达到阈值才 VACUUM
            long pageSize = pragmaLong(statement, "PRAGMA page_size");
            long pageCount = pragmaLong(statement, "PRAGMA page_count");
            long freelistCount = pragmaLong(statement, "PRAGMA freelist_count");
            long dbBytes = pageSize * pageCount;
            long freeBytes = pageSize * freelistCount;
            double freeRatio = dbBytes <= 0 ? 0d : (double) freeBytes / (double) dbBytes;

            boolean vacuumed = false;
            if (freeBytes >= vacuumMinFreeBytes && freeRatio >= vacuumMinFreeRatio) {
                log.info("SQLite 空闲页 {} MB / {} MB，开始 VACUUM ...",
                        freeBytes / 1048576, dbBytes / 1048576);
                statement.execute("VACUUM");
                vacuumed = true;
                log.info("SQLite VACUUM 完成，库文件缩小为 {} MB", Files.size(dbFile) / 1048576);
            }
            statement.execute("PRAGMA optimize");

            MaintenanceResult result = new MaintenanceResult(true, "OK", vacuumed, walPagesBefore,
                    dbBytes, freeBytes, vacuumMinFreeBytes, vacuumMinFreeRatio, disk[0], disk[1], diskLow, null);
            log.info("SQLite 保养完成: vacuumed={}, freeBytes={}, dbBytes={}, diskFree={}MB",
                    vacuumed, freeBytes, dbBytes, disk[0] / 1048576);
            return result;
        }
    }

    private long pragmaLong(Statement statement, String pragma) throws Exception {
        try (ResultSet rs = statement.executeQuery(pragma)) {
            return rs.next() ? rs.getLong(1) : 0L;
        }
    }

    private long[] diskFreeAndTotal(Path file) {
        try {
            FileStore store = Files.getFileStore(file.toAbsolutePath());
            return new long[]{store.getUsableSpace(), store.getTotalSpace()};
        } catch (Exception e) {
            log.debug("读取磁盘空间失败: {}", e.getMessage());
            return new long[]{Long.MAX_VALUE, Long.MAX_VALUE};
        }
    }

    /** 从 JDBC URL 解析磁盘文件路径；内存库或无法解析时返回 null。 */
    private Path resolveDatabaseFile() {
        try (Connection connection = dataSource.getConnection()) {
            String url = connection.getMetaData().getURL();
            if (url == null) {
                return null;
            }
            String raw = url.startsWith(SQLITE_PREFIX) ? url.substring(SQLITE_PREFIX.length()) : url;
            int q = raw.indexOf('?');
            if (q >= 0) {
                raw = raw.substring(0, q);
            }
            if (raw.isBlank() || ":memory:".equalsIgnoreCase(raw) || raw.startsWith("file:")) {
                return null;
            }
            return Paths.get(raw).toAbsolutePath().normalize();
        } catch (Exception e) {
            log.debug("解析数据库文件路径失败: {}", e.getMessage());
            return null;
        }
    }

    /** 最近一次保养的结果；{@code completed=false} 表示被跳过或失败。 */
    public record MaintenanceResult(
            boolean completed,
            String status,
            boolean vacuumed,
            long walCheckpointPages,
            long dbBytes,
            long freeBytes,
            long vacuumMinFreeBytes,
            double vacuumMinFreeRatio,
            long diskFreeBytes,
            long diskTotalBytes,
            boolean diskLow,
            String error) {

        static MaintenanceResult skipped(String reason) {
            return new MaintenanceResult(false, "SKIPPED", false, -1, 0, 0, 0, 0, 0, 0, false, reason);
        }

        static MaintenanceResult failed(String error) {
            return new MaintenanceResult(false, "FAILED", false, -1, 0, 0, 0, 0, 0, 0, false, error);
        }
    }
}

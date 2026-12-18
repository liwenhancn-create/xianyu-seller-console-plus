package com.feijimiao.xianyuassistant.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.feijimiao.xianyuassistant.entity.XianyuAccount;
import com.feijimiao.xianyuassistant.entity.XianyuCookie;
import com.feijimiao.xianyuassistant.entity.XianyuGoodsOrder;
import com.feijimiao.xianyuassistant.mapper.XianyuAccountMapper;
import com.feijimiao.xianyuassistant.mapper.XianyuCookieMapper;
import com.feijimiao.xianyuassistant.mapper.XianyuGoodsAutoDeliveryConfigMapper;
import com.feijimiao.xianyuassistant.mapper.XianyuGoodsInfoMapper;
import com.feijimiao.xianyuassistant.mapper.XianyuGoodsOrderMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 一键诊断包：把售后排查最需要的版本、环境、数据库概况、账号连接状态与最近日志
 * 打包成一个 zip 下载，买家不需要再截图、翻目录。
 *
 * <p>安全边界：<b>不包含</b>数据库文件、Cookie/Token 明文、AI Key、邮箱密码；日志文本在写入前
 * 再经过一遍脱敏（Cookie 分段、Authorization、password/token/secret、sk- 密钥、邮箱地址）。
 * 仍建议买家发出前自行确认日志里是否含不希望外泄的商品标题或聊天内容。</p>
 */
@Slf4j
@Service
public class DiagnosticBundleService {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 单个日志文件最多读取的尾部字节数 */
    private static final int MAX_LOG_BYTES = 256 * 1024;
    /** 日志最多保留的行数 */
    private static final int MAX_LOG_LINES = 600;
    /** 诊断包最多列出的最近发货失败条数 */
    private static final int MAX_FAILED_ORDERS = 10;
    /** 单条失败原因的最大字符数（超出截断） */
    private static final int MAX_FAIL_REASON_CHARS = 300;

    private static final Pattern AUTHORIZATION = Pattern.compile(
            "(?i)(authorization[\"']?\\s*[:=]\\s*[\"']?)(?:(?:bearer|basic|token)\\s+)?([^\\s,;\"'&}]+)");
    private static final Pattern KV_SECRET = Pattern.compile(
            "(?i)((?:set-)?cookie[a-z0-9_-]*|password|passwd|secret|token|access[_-]?token|refresh[_-]?token"
                    + "|api[_-]?key|webhook|mh5tk|m_h5_tk|unb)([\"']?\\s*[:=]\\s*[\"']?)([^\\s,;\"'&}]+)");
    private static final Pattern COOKIE_SEGMENT = Pattern.compile(
            "(?i)\\b(cookie2?|sgcookie|cna|isg|uc[134]|x5sec|_tb_token_|tfstk|dpool|_m_h5_tk(?:_enc)?)=([^\\s&;,\"']+)");
    private static final Pattern SK_KEY = Pattern.compile("sk-[A-Za-z0-9_\\-]{8,}");
    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern DATE_DIR = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    @Value("${app.version:3.5.33}")
    private String version;

    @Autowired(required = false)
    private XianyuAccountMapper xianyuAccountMapper;

    @Autowired(required = false)
    private XianyuCookieMapper xianyuCookieMapper;

    @Autowired(required = false)
    private XianyuGoodsAutoDeliveryConfigMapper xianyuGoodsAutoDeliveryConfigMapper;

    @Autowired(required = false)
    private XianyuGoodsInfoMapper xianyuGoodsInfoMapper;

    @Autowired(required = false)
    private XianyuGoodsOrderMapper xianyuGoodsOrderMapper;

    /**
     * 生成诊断包 zip 字节数组。任何单个数据源查询失败都不会让整包生成失败，
     * 只会在 summary 里记录错误摘要（诊断工具本身必须在系统异常时仍可用）。
     */
    public byte[] buildBundle() {
        Map<String, Object> summary = buildSummary();
        String logText = readRecentLog();
        String readme = buildReadme(summary);

        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
                putEntry(zip, "README.txt", readme.getBytes(StandardCharsets.UTF_8));
                putEntry(zip, "summary.json",
                        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsBytes(summary));
                putEntry(zip, "recent-log.txt", logText.getBytes(StandardCharsets.UTF_8));
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("生成诊断包失败: " + e.getClass().getSimpleName(), e);
        }
    }

    private void putEntry(ZipOutputStream zip, String name, byte[] content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content);
        zip.closeEntry();
    }

    private Map<String, Object> buildSummary() {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("tool", "XianYuSellerConsolePlus diagnostic bundle");
        summary.put("generatedAt", LocalDateTime.now().format(FMT));
        summary.put("appVersion", version);
        summary.put("os", System.getProperty("os.name") + " " + System.getProperty("os.version")
                + " (" + System.getProperty("os.arch") + ")");
        summary.put("java", System.getProperty("java.version") + " / " + System.getProperty("java.vendor"));
        summary.put("workingDir", Paths.get("").toAbsolutePath().toString());
        summary.put("db", dbInfo());
        summary.put("counts", safeCounts());
        summary.put("accounts", safeAccounts());
        summary.put("cookies", safeCookies());
        summary.put("recentFailedOrders", safeRecentFailedOrders());
        return summary;
    }

    private Map<String, Object> dbInfo() {
        Map<String, Object> db = new LinkedHashMap<>();
        try {
            Path main = Paths.get("dbdata", "xianyu_assistant.db");
            db.put("fileExists", Files.isRegularFile(main));
            db.put("sizeBytes", Files.isRegularFile(main) ? Files.size(main) : -1L);
            Path wal = Paths.get("dbdata", "xianyu_assistant.db-wal");
            db.put("walSizeBytes", Files.isRegularFile(wal) ? Files.size(wal) : 0L);
        } catch (Exception e) {
            db.put("error", e.getClass().getSimpleName());
        }
        return db;
    }

    private Map<String, Object> safeCounts() {
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("accounts", safeCount(() -> xianyuAccountMapper == null ? -1L : xianyuAccountMapper.selectCount(null)));
        counts.put("cookies", safeCount(() -> xianyuCookieMapper == null ? -1L : xianyuCookieMapper.selectCount(null)));
        counts.put("autoDeliveryConfigs", safeCount(() -> xianyuGoodsAutoDeliveryConfigMapper == null
                ? -1L : xianyuGoodsAutoDeliveryConfigMapper.selectCount(null)));
        counts.put("goods", safeCount(() -> xianyuGoodsInfoMapper == null ? -1L : xianyuGoodsInfoMapper.selectCount(null)));
        counts.put("orders", safeCount(() -> xianyuGoodsOrderMapper == null ? -1L : xianyuGoodsOrderMapper.countAll()));
        counts.put("failedOrders", safeCount(() -> xianyuGoodsOrderMapper == null ? -1L : xianyuGoodsOrderMapper.countDeliveryFail()));
        return counts;
    }

    private Object safeCount(java.util.function.LongSupplier query) {
        try {
            return query.getAsLong();
        } catch (Exception e) {
            log.warn("诊断包统计查询失败: error={}", e.getClass().getSimpleName());
            return "error:" + e.getClass().getSimpleName();
        }
    }

    /** 仅输出账号 ID/状态/连接开关，不含昵称、账号备注、手机号等身份信息。 */
    private List<Map<String, Object>> safeAccounts() {
        List<Map<String, Object>> list = new ArrayList<>();
        if (xianyuAccountMapper == null) return list;
        try {
            for (XianyuAccount account : xianyuAccountMapper.selectList(null)) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", account.getId());
                row.put("status", account.getStatus());
                row.put("websocketEnabled", account.getWebsocketEnabled());
                list.add(row);
            }
        } catch (Exception e) {
            Map<String, Object> error = new LinkedHashMap<>();
            error.put("error", e.getClass().getSimpleName());
            list.add(error);
        }
        return list;
    }

    /** 仅输出 Cookie 状态与到期时间，绝不含 cookie 文本、mH5Tk、WebSocket Token。 */
    private List<Map<String, Object>> safeCookies() {
        List<Map<String, Object>> list = new ArrayList<>();
        if (xianyuCookieMapper == null) return list;
        try {
            for (XianyuCookie cookie : xianyuCookieMapper.selectList(null)) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("accountId", cookie.getXianyuAccountId());
                row.put("cookieStatus", cookie.getCookieStatus());
                row.put("expireTime", cookie.getExpireTime() == null ? null : cookie.getExpireTime().toString());
                row.put("updatedTime", cookie.getUpdatedTime() == null ? null : cookie.getUpdatedTime().toString());
                row.put("tokenExpireTime", cookie.getTokenExpireTime());
                list.add(row);
            }
        } catch (Exception e) {
            Map<String, Object> error = new LinkedHashMap<>();
            error.put("error", e.getClass().getSimpleName());
            list.add(error);
        }
        return list;
    }

    /**
     * 最近发货失败摘要（state=-1，最多 {@value #MAX_FAILED_ORDERS} 条）：时间、账号、订单号/商品 ID 尾号、
     * 脱敏并截断后的失败原因。不含买家昵称、金额、聊天内容。
     */
    private List<Map<String, Object>> safeRecentFailedOrders() {
        List<Map<String, Object>> list = new ArrayList<>();
        if (xianyuGoodsOrderMapper == null) return list;
        try {
            for (XianyuGoodsOrder order : xianyuGoodsOrderMapper.selectRecentFailed(MAX_FAILED_ORDERS)) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("createTime", order.getCreateTime() == null ? null : order.getCreateTime().format(FMT));
                row.put("accountId", order.getXianyuAccountId());
                row.put("orderIdMasked", maskTail(order.getOrderId()));
                row.put("goodsIdMasked", maskTail(order.getXyGoodsId()));
                String reason = order.getFailReason() == null ? "" : sanitize(order.getFailReason());
                row.put("failReason", truncate(reason, MAX_FAIL_REASON_CHARS));
                list.add(row);
            }
        } catch (Exception e) {
            log.warn("诊断包失败订单摘要查询失败: error={}", e.getClass().getSimpleName());
            Map<String, Object> error = new LinkedHashMap<>();
            error.put("error", e.getClass().getSimpleName());
            list.add(error);
        }
        return list;
    }

    /** 只保留末 4 位，其余打码；过短或为空时不泄露原值。 */
    static String maskTail(String value) {
        if (value == null) return "";
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return "";
        if (trimmed.length() <= 4) return "****";
        return "****" + trimmed.substring(trimmed.length() - 4);
    }

    static String truncate(String value, int maxChars) {
        if (value == null) return "";
        if (value.length() <= maxChars) return value;
        return value.substring(0, maxChars) + "...";
    }

    /**
     * 读取最近一个日志日期的 all.log（不存在则 error.log）尾部，脱敏后返回。
     */
    String readRecentLog() {
        try {
            Path logRoot = Paths.get("logs").toAbsolutePath().normalize();
            if (!Files.isDirectory(logRoot)) {
                return "（未找到 logs 目录）";
            }
            Path latestDir = null;
            try (DirectoryStream<Path> dirs = Files.newDirectoryStream(logRoot)) {
                for (Path dir : dirs) {
                    String name = dir.getFileName().toString();
                    if (Files.isDirectory(dir) && DATE_DIR.matcher(name).matches()
                            && (latestDir == null || name.compareTo(latestDir.getFileName().toString()) > 0)) {
                        latestDir = dir;
                    }
                }
            }
            if (latestDir == null) {
                return "（logs 目录下没有日期子目录）";
            }
            Path logFile = latestDir.resolve("all.log");
            if (!Files.isRegularFile(logFile)) {
                logFile = latestDir.resolve("error.log");
            }
            if (!Files.isRegularFile(logFile)) {
                return "（" + latestDir.getFileName() + " 下未找到 all.log / error.log）";
            }
            String header = "=== " + logRoot.relativize(logFile).toString().replace('\\', '/')
                    + " (末尾最多 " + MAX_LOG_LINES + " 行，已脱敏) ===\n";
            return header + sanitize(tailText(logFile, MAX_LOG_BYTES, MAX_LOG_LINES));
        } catch (Exception e) {
            return "（读取日志失败: " + e.getClass().getSimpleName() + "）";
        }
    }

    /** 读取文件末尾最多 maxBytes 字节、最多 maxLines 行（UTF-8）。 */
    static String tailText(Path file, int maxBytes, int maxLines) throws IOException {
        long size = Files.size(file);
        long start = Math.max(0, size - maxBytes);
        int length = (int) (size - start);
        byte[] buffer = new byte[length];
        try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "r")) {
            raf.seek(start);
            raf.readFully(buffer);
        }
        String text = new String(buffer, StandardCharsets.UTF_8);
        if (start > 0) {
            // 从中间截断时丢掉第一行（可能是半个 UTF-8 字符或半条日志）
            int firstBreak = text.indexOf('\n');
            text = firstBreak >= 0 ? text.substring(firstBreak + 1) : text;
        }
        String[] lines = text.split("\r?\n", -1);
        if (lines.length > maxLines) {
            StringBuilder sb = new StringBuilder();
            for (int i = lines.length - maxLines; i < lines.length; i++) {
                sb.append(lines[i]).append('\n');
            }
            return sb.toString();
        }
        return text;
    }

    /** 脱敏日志文本：Authorization、凭据键值、Cookie 分段、sk- 密钥、邮箱地址统一替换为 ***。 */
    static String sanitize(String text) {
        if (text == null || text.isEmpty()) return "";
        String out = text;
        out = AUTHORIZATION.matcher(out).replaceAll("$1***");
        out = KV_SECRET.matcher(out).replaceAll("$1$2***");
        out = COOKIE_SEGMENT.matcher(out).replaceAll("$1=***");
        out = SK_KEY.matcher(out).replaceAll("sk-***");
        out = EMAIL.matcher(out).replaceAll("***@***");
        return out;
    }

    private String buildReadme(Map<String, Object> summary) {
        return "XianYuSellerConsolePlus 诊断包\n"
                + "生成时间: " + summary.get("generatedAt") + "\n"
                + "版本: " + summary.get("appVersion") + "\n\n"
                + "包含文件:\n"
                + "- summary.json: 版本、系统环境、数据库概况、账号与 Cookie 连接状态、最近 " + MAX_FAILED_ORDERS
                + " 条发货失败摘要（失败原因已脱敏；订单号/商品 ID 只留末 4 位；不含昵称、金额、聊天内容）\n"
                + "- recent-log.txt: 最近一次运行的日志末尾（最多 " + MAX_LOG_LINES + " 行，已脱敏）\n\n"
                + "本压缩包不包含数据库文件、Cookie 文本、Token、AI Key、邮箱密码。\n"
                + "日志中的 Cookie/Token/密码/密钥/邮箱已替换为 ***；仍可能含商品标题、聊天摘要等业务内容。\n"
                + "把本包发给他人排查前，建议先打开 recent-log.txt 浏览一遍，确认没有你不希望外泄的内容。\n";
    }
}

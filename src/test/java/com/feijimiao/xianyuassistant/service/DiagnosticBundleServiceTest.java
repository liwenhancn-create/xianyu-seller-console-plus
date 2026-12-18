package com.feijimiao.xianyuassistant.service;

import com.feijimiao.xianyuassistant.entity.XianyuGoodsOrder;
import com.feijimiao.xianyuassistant.mapper.XianyuGoodsOrderMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 诊断包测试：脱敏规则、日志尾部截取、zip 结构。
 */
class DiagnosticBundleServiceTest {

    @Test
    void sanitizeRemovesCredentialsAndEmails() {
        String raw = String.join("\n",
                "2026-12-18 INFO Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig",
                "Cookie: cookie2=abc123; _m_h5_tk=tk_secret_1; cna=cna_value",
                "password=Passw0rd! token=eyJleak api_key=my-secret-key",
                "model=deepseek key sk-1234567890abcdefOK",
                "mail to buyer@example.com for report",
                "reqId=abc123def456 正常日志保留");
        String out = DiagnosticBundleService.sanitize(raw);

        assertThat(out).doesNotContain("eyJhbGciOiJIUzI1NiJ9", "abc123;", "tk_secret_1",
                "cna_value", "Passw0rd!", "eyJleak", "my-secret-key", "sk-1234567890abcdefOK",
                "buyer@example.com");
        assertThat(out).contains("***");
        assertThat(out).contains("reqId=abc123def456");
        assertThat(out).contains("正常日志保留");
    }

    @Test
    void sanitizeHandlesJsonStyleAndSetCookie() {
        String raw = "{\"cookie_text\":\"secret-cookie\",\"accessToken\":\"tok-123\"} Set-Cookie: isg=isg-secret; Path=/";
        String out = DiagnosticBundleService.sanitize(raw);
        assertThat(out).doesNotContain("secret-cookie", "tok-123", "isg-secret");
    }

    @Test
    void sanitizeNullAndEmpty() {
        assertThat(DiagnosticBundleService.sanitize(null)).isEmpty();
        assertThat(DiagnosticBundleService.sanitize("")).isEmpty();
    }

    @Test
    void tailTextReadsLastLinesWithinByteBudget(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("all.log");
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= 200; i++) {
            sb.append("line-").append(i).append(": 0123456789abcdefghijklmnopqrstuvwxyz\n");
        }
        Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);

        String tail = DiagnosticBundleService.tailText(file, 200, 5);

        assertThat(tail).contains("line-200");
        String[] lines = tail.trim().split("\n");
        assertThat(lines.length).isLessThanOrEqualTo(5);
        // 第一条必须是完整行（不能是半截）
        assertThat(lines[0]).startsWith("line-");
    }

    @Test
    void tailTextKeepsWholeFileWhenSmallerThanBudget(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("all.log");
        Files.writeString(file, "a\nb\nc\n", StandardCharsets.UTF_8);
        assertThat(DiagnosticBundleService.tailText(file, 1024, 100)).isEqualTo("a\nb\nc\n");
    }

    @Test
    void buildBundleProducesReadmeSummaryAndSanitizedLog() throws Exception {
        DiagnosticBundleService service = new DiagnosticBundleService();
        ReflectionTestUtils.setField(service, "version", "9.9.9");

        byte[] zip = service.buildBundle();

        Map<String, String> entries = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                entries.put(entry.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }

        assertThat(entries.keySet()).contains("README.txt", "summary.json", "recent-log.txt");
        assertThat(entries.get("summary.json")).contains("\"appVersion\" : \"9.9.9\"");
        assertThat(entries.get("summary.json")).contains("\"counts\"");
        assertThat(entries.get("README.txt")).contains("不包含数据库文件");
    }

    @Test
    void buildBundleReportsMinusOneCountsWhenMappersUnavailable() throws Exception {
        DiagnosticBundleService service = new DiagnosticBundleService();
        ReflectionTestUtils.setField(service, "version", "9.9.9");
        byte[] zip = service.buildBundle();
        String summary = "";
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                if ("summary.json".equals(entry.getName())) {
                    summary = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        // 查询不可用时不能抛异常，用 -1 标记即可
        assertThat(summary).contains("\"accounts\" : -1");
        assertThat(summary).contains("\"orders\" : -1");
        assertThat(summary).contains("\"failedOrders\" : -1");
    }

    @Test
    void maskTailAndTruncateKeepOnlySafeFragments() {
        assertThat(DiagnosticBundleService.maskTail("4001234567890123")).isEqualTo("****0123");
        assertThat(DiagnosticBundleService.maskTail("abcd")).isEqualTo("****");
        assertThat(DiagnosticBundleService.maskTail(" ")).isEmpty();
        assertThat(DiagnosticBundleService.maskTail(null)).isEmpty();
        assertThat(DiagnosticBundleService.truncate("abcdef", 3)).isEqualTo("abc...");
        assertThat(DiagnosticBundleService.truncate("abc", 3)).isEqualTo("abc");
    }

    @Test
    void buildBundleIncludesSanitizedRecentFailedOrders() throws Exception {
        XianyuGoodsOrderMapper mapper = mock(XianyuGoodsOrderMapper.class);
        when(mapper.countAll()).thenReturn(120L);
        when(mapper.countDeliveryFail()).thenReturn(3);
        XianyuGoodsOrder failed = new XianyuGoodsOrder();
        failed.setId(1L);
        failed.setXianyuAccountId(2L);
        failed.setOrderId("4001234567890123");
        failed.setXyGoodsId("1109564848855");
        failed.setFailReason("发送超时 token=secret-token-xyz 买家 buyer@example.com 未收到");
        failed.setCreateTime(LocalDateTime.of(2026, 12, 18, 10, 30, 0));
        XianyuGoodsOrder longReason = new XianyuGoodsOrder();
        longReason.setXianyuAccountId(2L);
        longReason.setOrderId("4009999");
        longReason.setFailReason("x".repeat(400));
        when(mapper.selectRecentFailed(anyInt())).thenReturn(Arrays.asList(failed, longReason));

        DiagnosticBundleService service = new DiagnosticBundleService();
        ReflectionTestUtils.setField(service, "version", "9.9.9");
        ReflectionTestUtils.setField(service, "xianyuGoodsOrderMapper", mapper);
        byte[] zip = service.buildBundle();

        String summary = "";
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                if ("summary.json".equals(entry.getName())) {
                    summary = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        assertThat(summary).contains("\"failedOrders\" : 3");
        assertThat(summary).contains("\"recentFailedOrders\"");
        assertThat(summary).contains("2026-12-18 10:30:00", "****0123", "****8855", "****9999");
        assertThat(summary).doesNotContain("4001234567890123", "1109564848855", "4009999");
        assertThat(summary).doesNotContain("secret-token-xyz", "buyer@example.com");
        assertThat(summary).contains("发送超时 token=***");
        assertThat(summary).doesNotContain("x".repeat(301));
    }

    @Test
    void failedOrderQueryErrorDegradesToErrorEntry() throws Exception {
        XianyuGoodsOrderMapper mapper = mock(XianyuGoodsOrderMapper.class);
        when(mapper.selectRecentFailed(anyInt())).thenThrow(new RuntimeException("db locked"));
        when(mapper.countDeliveryFail()).thenThrow(new RuntimeException("db locked"));

        DiagnosticBundleService service = new DiagnosticBundleService();
        ReflectionTestUtils.setField(service, "version", "9.9.9");
        ReflectionTestUtils.setField(service, "xianyuGoodsOrderMapper", mapper);
        byte[] zip = service.buildBundle();

        String summary = "";
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                if ("summary.json".equals(entry.getName())) {
                    summary = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        assertThat(summary).contains("\"recentFailedOrders\"");
        assertThat(summary).contains("\"error\" : \"RuntimeException\"");
        assertThat(summary).contains("\"failedOrders\" : \"error:RuntimeException\"");
    }
}

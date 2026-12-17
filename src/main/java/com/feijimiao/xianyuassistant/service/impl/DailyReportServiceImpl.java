package com.feijimiao.xianyuassistant.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.feijimiao.xianyuassistant.entity.XianyuAccount;
import com.feijimiao.xianyuassistant.entity.XianyuCookie;
import com.feijimiao.xianyuassistant.entity.XianyuGoodsAutoReplyRecord;
import com.feijimiao.xianyuassistant.entity.XianyuGoodsOrder;
import com.feijimiao.xianyuassistant.entity.XianyuNotification;
import com.feijimiao.xianyuassistant.mapper.XianyuAccountMapper;
import com.feijimiao.xianyuassistant.mapper.XianyuCookieMapper;
import com.feijimiao.xianyuassistant.mapper.XianyuGoodsAutoReplyRecordMapper;
import com.feijimiao.xianyuassistant.mapper.XianyuGoodsOrderMapper;
import com.feijimiao.xianyuassistant.mapper.XianyuNotificationMapper;
import com.feijimiao.xianyuassistant.service.DailyReportService;
import com.feijimiao.xianyuassistant.service.EmailNotifyService;
import com.feijimiao.xianyuassistant.service.bo.DailyReportSnapshot;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 每日经营日报实现。数据来自本地 SQLite 的订单、自动回复记录、账号/Cookie 与站内通知表。
 */
@Slf4j
@Service
public class DailyReportServiceImpl implements DailyReportService {

    private static final DateTimeFormatter DAY_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final String DATETIME_PATTERN = "yyyy-MM-dd HH:mm:ss";

    @Autowired
    private XianyuGoodsOrderMapper orderMapper;

    @Autowired
    private XianyuGoodsAutoReplyRecordMapper autoReplyRecordMapper;

    @Autowired
    private XianyuAccountMapper accountMapper;

    @Autowired
    private XianyuCookieMapper cookieMapper;

    @Autowired
    private XianyuNotificationMapper notificationMapper;

    @Autowired
    private EmailNotifyService emailNotifyService;

    @Override
    public DailyReportSnapshot collect(LocalDate date) {
        DailyReportSnapshot snapshot = new DailyReportSnapshot();
        snapshot.setDate(date);

        String start = date.atStartOfDay().format(DateTimeFormatter.ofPattern(DATETIME_PATTERN));
        String end = date.plusDays(1).atStartOfDay().format(DateTimeFormatter.ofPattern(DATETIME_PATTERN));

        // 1. 当日订单与自动发货结果
        List<XianyuGoodsOrder> orders = orderMapper.selectByCreateTimeRange(start, end);
        if (orders != null) {
            for (XianyuGoodsOrder order : orders) {
                snapshot.setOrderTotal(snapshot.getOrderTotal() + 1);
                int state = order.getState() == null ? 0 : order.getState();
                if (state == 1) {
                    snapshot.setOrderSuccess(snapshot.getOrderSuccess() + 1);
                    snapshot.setRevenue(snapshot.getRevenue().add(parsePrice(order.getTotalPrice())));
                } else if (state == -1) {
                    snapshot.setOrderFailed(snapshot.getOrderFailed() + 1);
                } else {
                    snapshot.setOrderPending(snapshot.getOrderPending() + 1);
                }
            }
        }

        // 2. 当日自动回复记录
        List<XianyuGoodsAutoReplyRecord> replies = autoReplyRecordMapper.selectByCreateTimeRange(start, end);
        if (replies != null) {
            for (XianyuGoodsAutoReplyRecord reply : replies) {
                snapshot.setAutoReplyTotal(snapshot.getAutoReplyTotal() + 1);
                int state = reply.getState() == null ? 0 : reply.getState();
                if (state == 1) {
                    snapshot.setAutoReplySuccess(snapshot.getAutoReplySuccess() + 1);
                } else if (state == -1) {
                    snapshot.setAutoReplyFailed(snapshot.getAutoReplyFailed() + 1);
                }
            }
        }

        // 3. 账号与 Cookie 健康度
        List<XianyuAccount> accounts = accountMapper.selectList(null);
        List<XianyuCookie> cookies = cookieMapper.selectList(null);
        Map<Long, Integer> cookieStatusByAccount = new HashMap<>();
        if (cookies != null) {
            for (XianyuCookie cookie : cookies) {
                if (cookie.getXianyuAccountId() != null) {
                    cookieStatusByAccount.put(cookie.getXianyuAccountId(), cookie.getCookieStatus());
                }
            }
        }
        if (accounts != null) {
            snapshot.setAccountTotal(accounts.size());
            for (XianyuAccount account : accounts) {
                Integer cookieStatus = cookieStatusByAccount.get(account.getId());
                boolean cookieValid = cookieStatus != null && cookieStatus == 1;
                Integer status = account.getStatus();
                boolean riskPaused = status != null && status < 0;
                if (cookieValid && !riskPaused) {
                    snapshot.setAccountHealthy(snapshot.getAccountHealthy() + 1);
                } else {
                    String reason;
                    if (!cookieValid) {
                        reason = "Cookie 已失效";
                    } else if (status != null && status == -1) {
                        reason = "需要手机号验证";
                    } else {
                        reason = "需要滑块验证";
                    }
                    snapshot.getAbnormalAccounts().add(displayName(account) + "（" + reason + "）");
                }
            }
        }

        // 4. 当日新增站内通知
        QueryWrapper<XianyuNotification> notificationQuery = new QueryWrapper<>();
        notificationQuery.ge("created_time", start).lt("created_time", end);
        Long notificationCount = notificationMapper.selectCount(notificationQuery);
        snapshot.setNotificationCount(notificationCount == null ? 0 : notificationCount.intValue());

        return snapshot;
    }

    @Override
    public String renderHtml(DailyReportSnapshot s) {
        StringBuilder sb = new StringBuilder();
        sb.append("<div style='font-family:Arial,Microsoft YaHei,sans-serif;max-width:640px;margin:0 auto;padding:20px;color:#333;'>");
        sb.append("<h2 style='color:#2563eb;border-bottom:2px solid #2563eb;padding-bottom:10px;'>")
                .append(escape("Xianyu Seller Console Plus · 经营日报"))
                .append("</h2>");
        sb.append("<p style='margin:8px 0;color:#666;'>统计日期：<strong>")
                .append(escape(s.getDate() == null ? LocalDate.now().format(DAY_FORMATTER) : s.getDate().format(DAY_FORMATTER)))
                .append("</strong>（当日 00:00 - 24:00）</p>");

        sb.append("<table style='width:100%;border-collapse:collapse;margin:16px 0;'>");
        appendSectionHeader(sb, "今日订单");
        appendRow(sb, "订单总数", String.valueOf(s.getOrderTotal()), "#333");
        appendRow(sb, "自动发货成功", String.valueOf(s.getOrderSuccess()), "#16a34a");
        appendRow(sb, "待发货", String.valueOf(s.getOrderPending()), s.getOrderPending() > 0 ? "#d97706" : "#333");
        appendRow(sb, "发货失败", String.valueOf(s.getOrderFailed()), s.getOrderFailed() > 0 ? "#dc2626" : "#333");
        appendRow(sb, "成交额（成功订单）", "¥" + s.getRevenue().toPlainString(), "#333");
        appendSectionHeader(sb, "自动回复");
        appendRow(sb, "回复总数", String.valueOf(s.getAutoReplyTotal()), "#333");
        appendRow(sb, "成功 / 失败", s.getAutoReplySuccess() + " / " + s.getAutoReplyFailed(),
                s.getAutoReplyFailed() > 0 ? "#dc2626" : "#333");
        appendSectionHeader(sb, "账号状态");
        appendRow(sb, "账号总数", String.valueOf(s.getAccountTotal()), "#333");
        appendRow(sb, "在线可用", String.valueOf(s.getAccountHealthy()),
                s.getAccountHealthy() < s.getAccountTotal() ? "#d97706" : "#16a34a");
        appendRow(sb, "当日站内通知", String.valueOf(s.getNotificationCount()), "#333");
        sb.append("</table>");

        if (!s.getAbnormalAccounts().isEmpty()) {
            sb.append("<div style='background:#fef2f2;border-left:4px solid #dc2626;padding:12px 16px;margin:12px 0;border-radius:4px;'>");
            sb.append("<p style='margin:4px 0;font-weight:bold;color:#b91c1c;'>需要处理的账号</p>");
            sb.append("<ul style='margin:6px 0;padding-left:20px;color:#7f1d1d;'>");
            for (String abnormal : s.getAbnormalAccounts()) {
                sb.append("<li style='margin:4px 0;'>").append(escape(abnormal)).append("</li>");
            }
            sb.append("</ul></div>");
        } else if (s.getAccountTotal() > 0) {
            sb.append("<p style='color:#16a34a;margin:12px 0;'>所有账号状态正常。</p>");
        }

        sb.append("<div style='color:#999;font-size:12px;margin-top:20px;border-top:1px solid #eee;padding-top:10px;'>");
        sb.append("此邮件由 Xianyu Seller Console Plus 每日 22:00 自动发送；可在 系统设置 → 邮箱通知 中关闭或立即手动触发。");
        sb.append("</div></div>");
        return sb.toString();
    }

    @Override
    public String sendDailyReport(LocalDate date) {
        LocalDate target = date == null ? LocalDate.now() : date;
        DailyReportSnapshot snapshot = collect(target);
        String subject = buildSubject(snapshot);
        String html = renderHtml(snapshot);
        return emailNotifyService.sendDailyReportEmail(subject, html);
    }

    /**
     * 每天 22:00 自动发送当日经营日报（cron 可通过 XIANYU_ASSISTANT_DAILY_REPORT_CRON 覆盖）。
     */
    @Scheduled(cron = "${app.daily-report.cron:0 0 22 * * *}")
    public void sendScheduledDailyReport() {
        LocalDate today = LocalDate.now();
        try {
            if (!emailNotifyService.isDailyReportEnabled()) {
                log.debug("每日经营日报未启用，跳过发送");
                return;
            }
            if (!emailNotifyService.isEmailConfigured()) {
                log.warn("邮箱未配置，跳过每日经营日报发送");
                return;
            }
            String error = sendDailyReport(today);
            if (error == null) {
                log.info("每日经营日报发送成功: date={}", today);
            } else {
                log.error("每日经营日报发送失败: date={}, error={}", today, error);
            }
        } catch (Exception e) {
            log.error("每日经营日报生成或发送异常: date={}", today, e);
        }
    }

    private String buildSubject(DailyReportSnapshot s) {
        String dateText = s.getDate() == null ? LocalDate.now().format(DAY_FORMATTER) : s.getDate().format(DAY_FORMATTER);
        return "【Plus 经营日报】" + dateText + " 订单 " + s.getOrderTotal()
                + " · 发货成功 " + s.getOrderSuccess()
                + " · 失败 " + s.getOrderFailed();
    }

    private static void appendSectionHeader(StringBuilder sb, String title) {
        sb.append("<tr><td colspan='2' style='padding:10px 12px;background:#eff6ff;color:#1d4ed8;font-weight:bold;border-bottom:1px solid #dbeafe;'>")
                .append(escape(title)).append("</td></tr>");
    }

    private static void appendRow(StringBuilder sb, String label, String value, String valueColor) {
        sb.append("<tr>");
        sb.append("<td style='padding:8px 12px;border-bottom:1px solid #f0f0f0;color:#555;'>").append(escape(label)).append("</td>");
        sb.append("<td style='padding:8px 12px;border-bottom:1px solid #f0f0f0;text-align:right;font-weight:bold;color:")
                .append(valueColor).append(";'>").append(escape(value)).append("</td>");
        sb.append("</tr>");
    }

    private static BigDecimal parsePrice(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    private static String displayName(XianyuAccount account) {
        if (account == null) {
            return "未知账号";
        }
        if (account.getNickname() != null && !account.getNickname().trim().isEmpty()) {
            return account.getNickname().trim();
        }
        if (account.getAccountNote() != null && !account.getAccountNote().trim().isEmpty()) {
            return account.getAccountNote().trim();
        }
        return "账号" + account.getId();
    }

    private static String escape(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}

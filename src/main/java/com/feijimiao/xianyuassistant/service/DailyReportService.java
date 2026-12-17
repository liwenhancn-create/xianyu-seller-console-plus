package com.feijimiao.xianyuassistant.service;

import com.feijimiao.xianyuassistant.service.bo.DailyReportSnapshot;

import java.time.LocalDate;

/**
 * 每日经营日报：汇总单日订单、发货、自动回复与账号状态，并通过邮件推送给卖家。
 */
public interface DailyReportService {

    /**
     * 汇总指定自然日的经营数据。
     */
    DailyReportSnapshot collect(LocalDate date);

    /**
     * 将快照渲染为 HTML 邮件正文。
     */
    String renderHtml(DailyReportSnapshot snapshot);

    /**
     * 生成并发送指定自然日的日报邮件。
     *
     * @return 成功返回 null，失败返回错误信息
     */
    String sendDailyReport(LocalDate date);
}

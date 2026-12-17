package com.feijimiao.xianyuassistant.service.bo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 每日经营日报数据快照（按自然日统计）。
 */
@Data
public class DailyReportSnapshot {

    /** 统计日期 */
    private LocalDate date;

    /** 当日新增订单数（含各状态） */
    private int orderTotal;

    /** 自动发货成功数 */
    private int orderSuccess;

    /** 待发货数 */
    private int orderPending;

    /** 发货失败数 */
    private int orderFailed;

    /** 成功订单成交额合计 */
    private BigDecimal revenue = BigDecimal.ZERO;

    /** 当日自动回复记录数 */
    private int autoReplyTotal;

    /** 自动回复成功数 */
    private int autoReplySuccess;

    /** 自动回复失败数 */
    private int autoReplyFailed;

    /** 账号总数 */
    private int accountTotal;

    /** Cookie 有效且未被风控的账号数 */
    private int accountHealthy;

    /** 当日系统通知条数 */
    private int notificationCount;

    /** 异常账号描述（昵称/备注 + 原因） */
    private List<String> abnormalAccounts = new ArrayList<>();
}

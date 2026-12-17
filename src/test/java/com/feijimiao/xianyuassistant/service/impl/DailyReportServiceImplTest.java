package com.feijimiao.xianyuassistant.service.impl;

import com.feijimiao.xianyuassistant.entity.XianyuAccount;
import com.feijimiao.xianyuassistant.entity.XianyuCookie;
import com.feijimiao.xianyuassistant.entity.XianyuGoodsAutoReplyRecord;
import com.feijimiao.xianyuassistant.entity.XianyuGoodsOrder;
import com.feijimiao.xianyuassistant.mapper.XianyuAccountMapper;
import com.feijimiao.xianyuassistant.mapper.XianyuCookieMapper;
import com.feijimiao.xianyuassistant.mapper.XianyuGoodsAutoReplyRecordMapper;
import com.feijimiao.xianyuassistant.mapper.XianyuGoodsOrderMapper;
import com.feijimiao.xianyuassistant.mapper.XianyuNotificationMapper;
import com.feijimiao.xianyuassistant.service.EmailNotifyService;
import com.feijimiao.xianyuassistant.service.bo.DailyReportSnapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DailyReportServiceImplTest {

    @Mock
    private XianyuGoodsOrderMapper orderMapper;

    @Mock
    private XianyuGoodsAutoReplyRecordMapper autoReplyRecordMapper;

    @Mock
    private XianyuAccountMapper accountMapper;

    @Mock
    private XianyuCookieMapper cookieMapper;

    @Mock
    private XianyuNotificationMapper notificationMapper;

    @Mock
    private EmailNotifyService emailNotifyService;

    @InjectMocks
    private DailyReportServiceImpl service;

    private static XianyuGoodsOrder order(int state, String price) {
        XianyuGoodsOrder order = new XianyuGoodsOrder();
        order.setState(state);
        order.setTotalPrice(price);
        order.setGoodsTitle("测试商品");
        return order;
    }

    private static XianyuAccount account(long id, String nickname, int status) {
        XianyuAccount account = new XianyuAccount();
        account.setId(id);
        account.setNickname(nickname);
        account.setStatus(status);
        return account;
    }

    private static XianyuCookie cookie(long accountId, int status) {
        XianyuCookie cookie = new XianyuCookie();
        cookie.setXianyuAccountId(accountId);
        cookie.setCookieStatus(status);
        return cookie;
    }

    private static XianyuGoodsAutoReplyRecord reply(int state) {
        XianyuGoodsAutoReplyRecord record = new XianyuGoodsAutoReplyRecord();
        record.setState(state);
        return record;
    }

    @Test
    void collectAggregatesOrdersRepliesAccountsAndAlerts() {
        LocalDate today = LocalDate.of(2026, 12, 17);
        when(orderMapper.selectByCreateTimeRange(anyString(), anyString())).thenReturn(Arrays.asList(
                order(1, "10.50"),
                order(1, "9.50"),
                order(0, null),
                order(-1, null)
        ));
        when(autoReplyRecordMapper.selectByCreateTimeRange(anyString(), anyString())).thenReturn(Arrays.asList(reply(1), reply(-1), reply(0)));
        when(accountMapper.selectList(any())).thenReturn(Arrays.asList(
                account(1L, "示例账号A", 1),
                account(2L, "示例账号B", 1),
                account(3L, null, -2)
        ));
        when(cookieMapper.selectList(any())).thenReturn(Arrays.asList(
                cookie(1L, 2),
                cookie(2L, 1),
                cookie(3L, 1)
        ));
        when(notificationMapper.selectCount(any())).thenReturn(3L);

        DailyReportSnapshot snapshot = service.collect(today);

        assertThat(snapshot.getDate()).isEqualTo(today);
        assertThat(snapshot.getOrderTotal()).isEqualTo(4);
        assertThat(snapshot.getOrderSuccess()).isEqualTo(2);
        assertThat(snapshot.getOrderPending()).isEqualTo(1);
        assertThat(snapshot.getOrderFailed()).isEqualTo(1);
        assertThat(snapshot.getRevenue()).isEqualByComparingTo(new BigDecimal("20.00"));
        assertThat(snapshot.getAutoReplyTotal()).isEqualTo(3);
        assertThat(snapshot.getAutoReplySuccess()).isEqualTo(1);
        assertThat(snapshot.getAutoReplyFailed()).isEqualTo(1);
        assertThat(snapshot.getAccountTotal()).isEqualTo(3);
        assertThat(snapshot.getAccountHealthy()).isEqualTo(1);
        assertThat(snapshot.getNotificationCount()).isEqualTo(3);
        assertThat(snapshot.getAbnormalAccounts()).containsExactly(
                "示例账号A（Cookie 已失效）",
                "账号3（需要滑块验证）"
        );
    }

    @Test
    void renderHtmlContainsKeyMetricsAndEscapesAbnormalAccountName() {
        DailyReportSnapshot snapshot = new DailyReportSnapshot();
        snapshot.setDate(LocalDate.of(2026, 12, 17));
        snapshot.setOrderTotal(2);
        snapshot.setOrderSuccess(1);
        snapshot.setOrderFailed(1);
        snapshot.setRevenue(new BigDecimal("12.00"));
        snapshot.setAccountTotal(1);
        snapshot.getAbnormalAccounts().add("<b>账号</b>（Cookie 已失效）");

        String html = service.renderHtml(snapshot);

        assertThat(html).contains("经营日报");
        assertThat(html).contains("2026-12-17");
        assertThat(html).contains("¥12.00");
        assertThat(html).contains("需要处理的账号");
        assertThat(html).contains("&lt;b&gt;账号&lt;/b&gt;");
        assertThat(html).doesNotContain("<b>账号</b>");
    }

    @Test
    void sendDailyReportDelegatesToEmailService() {
        when(orderMapper.selectByCreateTimeRange(anyString(), anyString())).thenReturn(Collections.emptyList());
        when(autoReplyRecordMapper.selectByCreateTimeRange(anyString(), anyString())).thenReturn(Collections.emptyList());
        when(accountMapper.selectList(any())).thenReturn(Collections.emptyList());
        when(cookieMapper.selectList(any())).thenReturn(Collections.emptyList());
        when(notificationMapper.selectCount(any())).thenReturn(0L);
        when(emailNotifyService.sendDailyReportEmail(anyString(), anyString())).thenReturn(null);

        String error = service.sendDailyReport(LocalDate.of(2026, 12, 17));

        assertThat(error).isNull();
        verify(emailNotifyService).sendDailyReportEmail(
                org.mockito.ArgumentMatchers.contains("2026-12-17"),
                org.mockito.ArgumentMatchers.contains("经营日报")
        );
    }
}

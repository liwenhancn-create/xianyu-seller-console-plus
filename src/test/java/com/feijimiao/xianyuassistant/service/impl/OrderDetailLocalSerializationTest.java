package com.feijimiao.xianyuassistant.service.impl;

import com.feijimiao.xianyuassistant.entity.XianyuGoodsOrder;
import com.feijimiao.xianyuassistant.mapper.XianyuGoodsOrderMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * 3.5.37 P0 回归：发货记录详情本地拉取不再因 LocalDateTime 序列化失败而报“获取订单详情失败”。
 */
@ExtendWith(MockitoExtension.class)
class OrderDetailLocalSerializationTest {

    @Mock
    private XianyuGoodsOrderMapper orderMapper;

    @InjectMocks
    private OrderServiceImpl service;

    @Test
    void localOrderDetailSerializesDateTimeFieldsInsteadOfFailing() {
        XianyuGoodsOrder order = new XianyuGoodsOrder();
        order.setOrderId("3316622270220005457");
        order.setXianyuAccountId(1L);
        order.setGoodsTitle("测试商品");
        order.setBuyerUserName("买家A");
        order.setContent("发货内容");
        order.setState(1);
        order.setConfirmState(0);
        order.setCreateTime(LocalDateTime.of(2026, 12, 18, 13, 21, 50));
        order.setOrderCreateTime(LocalDateTime.of(2026, 12, 18, 13, 20, 0));
        when(orderMapper.selectByAccountIdAndOrderId(1L, "3316622270220005457")).thenReturn(order);

        String json = service.getOrderDetailFromLocal(1L, "3316622270220005457");

        assertThat(json).isNotNull();
        assertThat(json).contains("3316622270220005457");
        assertThat(json).contains("2026-12-18");
        assertThat(json).contains("测试商品");
        assertThat(json).contains("发货内容");
    }
}

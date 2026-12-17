package com.feijimiao.xianyuassistant.webhook.dto;

import lombok.Data;

import java.util.List;

/**
 * Webhook 投递历史分页响应。
 *
 * <p>按 ID 倒序的游标分页：{@code nextBeforeId} 传入下一次请求的 {@code beforeId}
 * 即可继续加载更早记录；{@code hasMore=false} 表示已到最早一条。</p>
 */
@Data
public class WebhookDeliveryPageVO {
    private List<WebhookDeliveryVO> items;
    private boolean hasMore;
    private Long nextBeforeId;
    private int limit;
    private String status;
}

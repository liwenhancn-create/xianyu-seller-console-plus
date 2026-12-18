package com.feijimiao.xianyuassistant.controller.dto;

import lombok.Data;

/**
 * 首次上手向导状态：通过真实数据判断买家已走到哪一步，而不是写死的静态提示。
 */
@Data
public class OnboardingStatusRespDTO {

    /** 已添加的闲鱼账号数 */
    private long accountCount;

    /** Cookie 状态正常的账号数（cookie_status = 1） */
    private long onlineCount;

    /** 已配置的自动发货规则数 */
    private long autoDeliveryConfigCount;

    /** 是否已绑定至少一个闲鱼账号 */
    private boolean accountBound;

    /** 是否已配置至少一条自动发货规则 */
    private boolean autoDeliveryConfigured;

    /** 向导中的可检测步骤是否全部完成 */
    private boolean completed;
}

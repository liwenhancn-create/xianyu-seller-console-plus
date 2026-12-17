package com.feijimiao.xianyuassistant.service.impl;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TokenFailureDiagnosisTest {

    @Test
    void 会话过期给出重新扫码建议() {
        assertThat(WebSocketTokenServiceImpl.diagnoseTokenFailure("FAIL_SYS_SESSION_EXPIRED::Session过期"))
                .contains("重新扫码登录");
        assertThat(WebSocketTokenServiceImpl.diagnoseTokenFailure("FAIL_SYS_TOKEN_EXOIRED::令牌过期"))
                .contains("重新扫码登录");
    }

    @Test
    void 滑块与风控给出停止重试建议() {
        assertThat(WebSocketTokenServiceImpl.diagnoseTokenFailure("FAIL_SYS_USER_VALIDATE::需要验证"))
                .contains("滑块验证");
        assertThat(WebSocketTokenServiceImpl.diagnoseTokenFailure("RGV587_ERROR::SM::哎哟喂,被挤爆啦"))
                .contains("风控");
    }

    @Test
    void 未知与空摘要不抛异常() {
        assertThat(WebSocketTokenServiceImpl.diagnoseTokenFailure(null)).contains("未返回状态项");
        assertThat(WebSocketTokenServiceImpl.diagnoseTokenFailure("[]")).contains("未返回状态项");
        assertThat(WebSocketTokenServiceImpl.diagnoseTokenFailure("FAIL_SYS_SOMETHING_NEW::未知"))
                .contains("未归类");
    }
}

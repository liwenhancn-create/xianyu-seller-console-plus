package com.feijimiao.xianyuassistant.service.impl;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EmailNotifyCooldownTest {

    @Test
    void sameAccountAndAlertTypeIsSuppressedUntilCooldownIsReleased() {
        EmailNotifyServiceImpl service = new EmailNotifyServiceImpl();

        assertThat(service.enterAlertCooldown(1L, "cookie_expire")).isTrue();
        assertThat(service.enterAlertCooldown(1L, "cookie_expire")).isFalse();
        assertThat(service.enterAlertCooldown(2L, "cookie_expire")).isTrue();
        assertThat(service.enterAlertCooldown(1L, "ws_disconnect")).isTrue();

        service.releaseAlertCooldown(1L, "cookie_expire");
        assertThat(service.enterAlertCooldown(1L, "cookie_expire")).isTrue();
    }
}

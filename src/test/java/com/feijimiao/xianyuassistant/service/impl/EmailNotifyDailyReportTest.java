package com.feijimiao.xianyuassistant.service.impl;

import com.feijimiao.xianyuassistant.service.SysSettingService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EmailNotifyDailyReportTest {

    @Test
    void dailyReportEnabledDefaultsToTrueWhenSettingIsMissing() {
        SysSettingService sysSettingService = mock(SysSettingService.class);
        EmailNotifyServiceImpl service = new EmailNotifyServiceImpl();
        ReflectionTestUtils.setField(service, "sysSettingService", sysSettingService);

        when(sysSettingService.getSettingValue("daily_report_enabled")).thenReturn(null);
        assertThat(service.isDailyReportEnabled()).isTrue();

        when(sysSettingService.getSettingValue("daily_report_enabled")).thenReturn("");
        assertThat(service.isDailyReportEnabled()).isTrue();

        when(sysSettingService.getSettingValue("daily_report_enabled")).thenReturn("0");
        assertThat(service.isDailyReportEnabled()).isFalse();

        when(sysSettingService.getSettingValue("daily_report_enabled")).thenReturn("1");
        assertThat(service.isDailyReportEnabled()).isTrue();

        when(sysSettingService.getSettingValue("daily_report_enabled")).thenReturn("true");
        assertThat(service.isDailyReportEnabled()).isTrue();
    }
}

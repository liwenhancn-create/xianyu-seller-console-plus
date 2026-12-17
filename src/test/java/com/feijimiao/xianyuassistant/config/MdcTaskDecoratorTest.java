package com.feijimiao.xianyuassistant.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class MdcTaskDecoratorTest {

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void propagatesRequestIdToAsyncRunnableAndRestoresCallerContext() {
        MDC.put(RequestCorrelationFilter.MDC_KEY, "req-12345678");
        MdcTaskDecorator decorator = new MdcTaskDecorator();
        AtomicReference<String> seen = new AtomicReference<>();

        Runnable task = decorator.decorate(() -> seen.set(MDC.get(RequestCorrelationFilter.MDC_KEY)));
        MDC.clear();
        task.run();

        assertEquals("req-12345678", seen.get());
        assertNull(MDC.get(RequestCorrelationFilter.MDC_KEY));
    }

    @Test
    void doesNotLeakRequestIdBetweenReusedWorkerThreads() {
        MDC.put(RequestCorrelationFilter.MDC_KEY, "req-first-0001");
        MdcTaskDecorator decorator = new MdcTaskDecorator();
        Runnable first = decorator.decorate(() -> { });

        MDC.clear();
        Runnable second = decorator.decorate(() -> assertEquals(null, MDC.get(RequestCorrelationFilter.MDC_KEY)));

        // 模拟同一工作线程先执行带编号的任务，再执行无编号任务
        first.run();
        MDC.clear();
        AtomicReference<String> leaked = new AtomicReference<>();
        decorator.decorate(() -> leaked.set(MDC.get(RequestCorrelationFilter.MDC_KEY))).run();
        second.run();

        assertNull(leaked.get());
    }
}

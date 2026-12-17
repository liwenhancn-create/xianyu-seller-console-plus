package com.feijimiao.xianyuassistant.config;

import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;

import java.util.Map;

/**
 * 将提交异步任务时的日志 MDC（含 {@code requestId}）带到工作线程。
 *
 * <p>事件监听器、发货、邮件通知等 {@code @Async} 任务在独立线程池执行，
 * 默认行为下工作线程没有 MDC，异步日志里的 {@code reqId} 为空，无法与发起请求
 * 关联。本装饰器在提交时抓取 MDC 快照，执行时写入、结束后恢复工作线程原有值，
 * 避免复用线程时把上一个任务的编号残留给下一个任务。</p>
 */
public class MdcTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable runnable) {
        Map<String, String> captured = MDC.getCopyOfContextMap();
        return () -> {
            Map<String, String> previous = MDC.getCopyOfContextMap();
            try {
                if (captured == null) {
                    MDC.clear();
                } else {
                    MDC.setContextMap(captured);
                }
                runnable.run();
            } finally {
                if (previous == null) {
                    MDC.clear();
                } else {
                    MDC.setContextMap(previous);
                }
            }
        };
    }
}

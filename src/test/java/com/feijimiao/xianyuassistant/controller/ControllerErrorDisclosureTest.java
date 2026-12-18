package com.feijimiao.xianyuassistant.controller;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 契约测试：控制器不得把泛化异常（Exception / RuntimeException / IOException 等）的原始消息透传给前端。
 *
 * <p>背景（3.5.36）：此前 27 个控制器里有 100 多处
 * {@code catch (Exception e) { log.error(...); return ResultObject.failed("xx失败: " + e.getMessage()); }}
 * 把 SQL、文件路径、第三方接口的原始报错直接拼进响应文案。现在统一成：
 * 业务可预期错误抛 {@link com.feijimiao.xianyuassistant.exception.BusinessException}（由
 * {@code GlobalExceptionHandler} 原样返回业务文案）；非预期异常直接冒泡，由
 * {@code GlobalExceptionHandler#handleException} 记完整堆栈并返回统一文案「系统繁忙，请稍后再试」，
 * 调用方凭响应头 {@code X-Request-Id} 到本地日志定位。</p>
 *
 * <p>本测试守住这条线：泛化 catch 块里，异常消息只允许进日志/审计，不允许出现在任何响应文案构造中。
 * 只在 {@code catch (BusinessException e)} 或专门的业务异常类型里取 {@code getMessage()} 是允许的。</p>
 */
class ControllerErrorDisclosureTest {

    private static final Path CONTROLLER_DIR = Path.of(
            "src/main/java/com/feijimiao/xianyuassistant/controller");

    /** 被视为“泛化异常”的类型：它们的 message 属于内部实现细节 */
    private static final Set<String> GENERIC_TYPES = Set.of(
            "Exception", "RuntimeException", "Throwable", "IOException", "Error",
            "java.lang.Exception", "java.lang.RuntimeException", "java.lang.Throwable",
            "java.io.IOException");

    private static final Pattern CATCH_HEAD = Pattern.compile("\\bcatch\\s*\\(([^)]*)\\)");

    /** 一行里同时出现异常消息与这些“响应出口”关键字，即构成透传 */
    private static final Pattern RESPONSE_SINK = Pattern.compile(
            "(\\breturn\\b|\\bfailed\\s*\\(|\\bvalidateFailed\\s*\\(|\\baddFailItem\\s*\\(|\\bsetMessage\\s*\\("
                    + "|\\bsendError\\s*\\(|\\bgetWriter\\s*\\(|\\bsetStatus\\s*\\()");

    private static final Pattern EXCEPTION_MESSAGE_USE = Pattern.compile(
            "\\.getMessage\\s*\\(\\s*\\)|\\.getLocalizedMessage\\s*\\(\\s*\\)");

    @Test
    void controllersMustNotExposeGenericExceptionMessages() throws IOException {
        assertThat(Files.isDirectory(CONTROLLER_DIR))
                .as("找不到控制器源码目录（测试应在项目根目录下运行）: %s", CONTROLLER_DIR.toAbsolutePath())
                .isTrue();

        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(CONTROLLER_DIR)) {
            List<Path> javaFiles = files
                    .filter(p -> p.toString().endsWith(".java"))
                    .sorted()
                    .toList();
            for (Path file : javaFiles) {
                violations.addAll(scan(file));
            }
        }

        assertThat(violations)
                .as("""
                        控制器把泛化异常的原始消息透传给了前端。请二选一：
                        1) 业务可预期错误：抛 BusinessException("给用户看的话")，由全局处理器返回；
                        2) 非预期异常：删掉 try/catch 或只 log，让 GlobalExceptionHandler 统一返回「系统繁忙，请稍后再试」。
                        详见 GlobalExceptionHandler 类注释。""")
                .isEmpty();
    }

    private List<String> scan(Path file) throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        List<String> violations = new ArrayList<>();
        String fileName = file.getFileName().toString();

        for (int i = 0; i < lines.size(); i++) {
            Matcher head = CATCH_HEAD.matcher(lines.get(i));
            if (!head.find()) {
                continue;
            }
            String typeList = parseTypeList(head.group(1));
            boolean generic = false;
            for (String part : typeList.split("\\|")) {
                if (GENERIC_TYPES.contains(part.trim())) {
                    generic = true;
                    break;
                }
            }
            if (!generic) {
                continue;
            }

            // 按花括号配对找出整个 catch 块（跳过长字符串字面量的粗略处理：控制器内日志文案不含花括号对不齐的情况）
            int depth = 0;
            int end = i;
            boolean opened = false;
            for (; end < lines.size(); end++) {
                String cur = stripLineComment(lines.get(end));
                if (end == i) {
                    // catch 行形如 "} catch (Exception e) {"：开头的 } 属于 try，从 ) 之后开始计数
                    int paren = cur.lastIndexOf(')');
                    cur = paren >= 0 ? cur.substring(paren + 1) : cur;
                }
                int opens = count(cur, '{');
                int closes = count(cur, '}');
                if (opens > 0) {
                    opened = true;
                }
                depth += opens - closes;
                if (opened && depth <= 0) {
                    break;
                }
            }

            for (int j = i; j <= Math.min(end, lines.size() - 1); j++) {
                String line = lines.get(j);
                if (line.contains("printStackTrace")) {
                    violations.add(fileName + ":" + (j + 1) + " 泛化 catch 里使用 printStackTrace，请交给日志："
                            + line.trim());
                }
                if (EXCEPTION_MESSAGE_USE.matcher(line).find() && RESPONSE_SINK.matcher(line).find()) {
                    violations.add(fileName + ":" + (j + 1) + " 泛化异常消息被拼进响应文案："
                            + line.trim());
                }
            }
        }
        return violations;
    }

    /** "final IOException | RuntimeException e" → "IOException | RuntimeException" */
    private static String parseTypeList(String catchParam) {
        String param = catchParam.trim();
        if (param.startsWith("final ")) {
            param = param.substring("final ".length()).trim();
        }
        int lastSpace = param.lastIndexOf(' ');
        return lastSpace < 0 ? param : param.substring(0, lastSpace).trim();
    }

    private static String stripLineComment(String line) {
        int idx = line.indexOf("//");
        return idx < 0 ? line : line.substring(0, idx);
    }

    private static int count(String text, char target) {
        int n = 0;
        for (int k = 0; k < text.length(); k++) {
            if (text.charAt(k) == target) {
                n++;
            }
        }
        return n;
    }
}

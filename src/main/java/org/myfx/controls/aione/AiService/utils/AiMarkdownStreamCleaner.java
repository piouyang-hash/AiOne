package org.myfx.controls.aione.AiService.utils;

import reactor.core.publisher.Flux;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/**
 * AI 流式 Flux 清洗 Markdown 工具
 * 规则：双引号 " 、反引号 ` 包裹的内容受保护，内部符号不清洗；仅清洗外部 Markdown 标识符
 */
public class AiMarkdownStreamCleaner {

    // 私有构造，工具类禁止实例化
    private AiMarkdownStreamCleaner() {}

    /**
     * 对外入口：处理流式 Flux<String>，输入输出均为 Flux
     * @param source 原始AI流式 Flux（带Markdown）
     * @return 清洗后纯文本 Flux
     */
    public static Flux<String> cleanMarkdownFlux(Flux<String> source) {
        return source.map(AiMarkdownStreamCleaner::cleanSingleFragment);
    }

    /**
     * 核心方法：清洗单个流片段字符串
     * 状态机：支持 双引号" + 反引号` 双保护符，成对区域内内容原样保留
     */
    public static String cleanSingleFragment(String rawText) {
        if (rawText == null || rawText.isEmpty()) {
            return "";
        }

        StringBuilder result = new StringBuilder();
        // 保护区域状态：是否处于引号/反引号内部
        boolean inProtectedArea = false;
        // 记录当前生效的保护符：'`' 或 '"'，用于成对匹配
        char currentProtectSymbol = 0;

        char[] chars = rawText.toCharArray();

        for (int i = 0; i < chars.length; i++) {
            char current = chars[i];

            // ========== 识别 反引号` / 双引号" 保护边界 ==========
            if (current == '"' || current == '`') {
                if (inProtectedArea) {
                    // 已在保护区，遇到匹配的闭合符，退出保护
                    if (currentProtectSymbol == current) {
                        inProtectedArea = false;
                        currentProtectSymbol = 0;
                    }
                } else {
                    // 不在保护区，开启新的保护区域
                    inProtectedArea = true;
                    currentProtectSymbol = current;
                }
                // 保护符本身保留到结果中
                result.append(current);
                continue;
            }

            // ========== 保护区域内：所有字符原样保留，不做任何清洗 ==========
            if (inProtectedArea) {
                result.append(current);
                continue;
            }

            // ========== 保护区域外：正常清洗 Markdown 标识符 ==========
            processMarkdownChar(i, chars, result);
        }

        // 后置处理块级 Markdown 语法
        return postProcessMdSyntax(result.toString());
    }

    /**
     * 逐字符清洗保护区外的行内 Markdown 符号
     * 过滤：* 斜体/加粗、_ 斜体/加粗
     */
    private static void processMarkdownChar(int index, char[] chars, StringBuilder sb) {
        char c = chars[index];

        // 过滤星号 *（斜体、加粗、列表）
        if (c == '*') {
            return;
        }
        // 过滤下划线 _（斜体、加粗）
        if (c == '_') {
            return;
        }

        // 普通字符直接追加
        sb.append(c);
    }

    /**
     * 后置处理：清洗块级 Markdown 语法（行首标记、链接、图片、分割线、引用、列表等）
     */
    private static String postProcessMdSyntax(String text) {
        String line = text;

        // 1. 清洗链接 [文本](url)
        line = replaceLinkSyntax(line);
        // 2. 清洗图片 ![alt](url)
        line = replaceImageSyntax(line);
        // 3. 清洗行首标题 # 、引用 > 、列表 -/*/+ 、有序列表 1. 2.
        line = removeLinePrefixMd(line);
        // 4. 清洗分割线 --- / *** / ___
        line = line.replaceAll("(?m)^[-*_]{3,}$", "");

        return line;
    }

    /**
     * 替换 Markdown 链接 [content](url)
     */
    private static String replaceLinkSyntax(String text) {
        List<Integer> leftBrackets = new ArrayList<>();
        char[] arr = text.toCharArray();
        StringBuilder sb = new StringBuilder();

        for (int i = 0; i < arr.length; i++) {
            if (arr[i] == '[') {
                leftBrackets.add(sb.length());
                continue;
            }
            if (arr[i] == ']' && !leftBrackets.isEmpty()) {
                int j = i + 1;
                if (j < arr.length && arr[j] == '(') {
                    while (j < arr.length && arr[j] != ')') j++;
                    i = j;
                }
                leftBrackets.remove(leftBrackets.size() - 1);
                continue;
            }
            sb.append(arr[i]);
        }
        return sb.toString();
    }

    /**
     * 替换 Markdown 图片 !![content](url)
     */
    private static String replaceImageSyntax(String text) {
        return text.replaceAll("!\\[(.*?)\\]\\(.*?\\)", "$1");
    }

    private static String removeLinePrefixMd(String text) {
        return text.replaceAll("(?m)^\\s*#{1,6}\\s", "")        // 标题 # ~ ######
                .replaceAll("(?m)^\\s*>\\s?", "")               // 引用 >
                .replaceAll("(?m)^\\s*[-*+]\\s", "")           // 无序列表 - * +
                .replaceAll("(?m)^\\s*\\d+\\.\\s", "");         // 有序列表 1. 2.
    }

    // ====================== 测试入口：读取 resources/markdown.txt ======================
    static void main(String[] args) {
        // 读取 resources 下 markdown.txt 文件，按行转为 Flux
        Flux<String> aiStream = readFileToFlux("markdown.txt");

        // 执行 Markdown 清洗
        Flux<String> resultStream = cleanMarkdownFlux(aiStream);

        // 控制台流式输出结果
        resultStream.subscribe(System.out::print);
    }

    /**
     * 读取 resources 目录下文件，按行生成 Flux<String>，自动关闭流防止资源泄漏
     */
    private static Flux<String> readFileToFlux(String fileName) {
        return Flux.using(
                // 初始化资源：获取文件流 + 缓冲读取器
                () -> {
                    InputStream is = AiMarkdownStreamCleaner.class.getClassLoader().getResourceAsStream(fileName);
                    if (is == null) {
                        throw new RuntimeException("资源文件 " + fileName + " 未找到，请检查 src/main/resources 目录");
                    }
                    return new BufferedReader(new InputStreamReader(is));
                },
                // 逐行读取转为 Flux 流
                reader -> Flux.fromIterable(() -> reader.lines().iterator()),
                // 最终关闭流资源
                reader -> {
                    try {
                        reader.close();
                    } catch (IOException e) {
                        e.printStackTrace();
                    }
                }
        );
    }
}
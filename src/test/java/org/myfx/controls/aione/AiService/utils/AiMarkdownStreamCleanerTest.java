package org.myfx.controls.aione.AiService.utils;

import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiMarkdownStreamCleanerTest {

    // ==================== 行内格式 ====================

    @Test
    void removesBoldItalicAndStrikethroughMarkers() {
        assertEquals("这是加粗和斜体和下划线和斜体和删除线",
                AiMarkdownStreamCleaner.cleanSingleFragment("这是**加粗**和*斜体*和__下划线__和_斜体_和~~删除线~~"));
    }

    @Test
    void keepsIdentifiersAndMultiplication() {
        assertEquals("变量 user_id 和 snake_case_name，乘法 2 * 3 和 2*3 和 a*b",
                AiMarkdownStreamCleaner.cleanSingleFragment("变量 user_id 和 snake_case_name，乘法 2 * 3 和 2*3 和 a*b"));
    }

    @Test
    void keepsSingleTildeButRemovesStrikethrough() {
        assertEquals("范围 1~2，删除线内容", AiMarkdownStreamCleaner.cleanSingleFragment("范围 1~2，~~删除线内容~~"));
    }

    @Test
    void handlesBackslashEscapes() {
        assertEquals("*不是斜体* 和 \\", AiMarkdownStreamCleaner.cleanSingleFragment("\\*不是斜体\\* 和 \\\\"));
    }

    // ==================== 块级格式 ====================

    @Test
    void removesHeadingPrefixes() {
        assertEquals("标题\n二级标题\n###无空格",
                AiMarkdownStreamCleaner.cleanSingleFragment("# 标题\n## 二级标题\n###无空格"));
    }

    @Test
    void removesQuotePrefixesIncludingNested() {
        assertEquals("引用内容\n嵌套引用\n两层",
                AiMarkdownStreamCleaner.cleanSingleFragment("> 引用内容\n>> 嵌套引用\n> > 两层"));
    }

    @Test
    void removesUnorderedAndOrderedListPrefixes() {
        assertEquals("第一项\n第二项\n第三项\n有序一\n有序二",
                AiMarkdownStreamCleaner.cleanSingleFragment("- 第一项\n+ 第二项\n* 第三项\n1. 有序一\n2) 有序二"));
    }

    @Test
    void removesHorizontalRules() {
        assertEquals("", AiMarkdownStreamCleaner.cleanSingleFragment("---\n***\n___\n- - -"));
        assertEquals("前\n后", AiMarkdownStreamCleaner.cleanSingleFragment("前\n---\n后"));
    }

    @Test
    void trimsLeadingIndentationOutsideCodeFence() {
        assertEquals("第一项\n第二项", AiMarkdownStreamCleaner.cleanSingleFragment("  - 第一项\n    - 第二项"));
    }

    // ==================== 链接和图片 ====================

    @Test
    void keepsLinkTextAndImageAlt() {
        assertEquals("看这里链接文本结束",
                AiMarkdownStreamCleaner.cleanSingleFragment("看这里[链接文本](https://example.com/a_b?x=1)结束"));
        assertEquals("图片alt文本结束",
                AiMarkdownStreamCleaner.cleanSingleFragment("图片![alt文本](https://example.com/a_b.png)结束"));
    }

    @Test
    void handlesNestedParenthesesInUrl() {
        assertEquals("wiki后文",
                AiMarkdownStreamCleaner.cleanSingleFragment("[wiki](https://x.com/a_(b))后文"));
    }

    @Test
    void preservesUnmatchedBracketsAsLiteralText() {
        assertEquals("数组 [1, 2, 3] 和 [未闭合",
                AiMarkdownStreamCleaner.cleanSingleFragment("数组 [1, 2, 3] 和 [未闭合"));
    }

    // ==================== 保护区域 ====================

    @Test
    void protectsContentInsideDoubleQuotes() {
        assertEquals("他说\"**不要清洗**和[链接](url)\"",
                AiMarkdownStreamCleaner.cleanSingleFragment("他说\"**不要清洗**和[链接](url)\""));
        assertEquals("\"**保留**\"后面去粗",
                AiMarkdownStreamCleaner.cleanSingleFragment("\"**保留**\"后面**去粗**"));
    }

    @Test
    void removesBackticksButPreservesInlineCodeContent() {
        assertEquals("调用user_id和a*b试试",
                AiMarkdownStreamCleaner.cleanSingleFragment("调用`user_id`和`a*b`试试"));
        assertEquals("双反引号code_span内容",
                AiMarkdownStreamCleaner.cleanSingleFragment("双反引号``code_span``内容"));
    }

    @Test
    void removesFenceLinesButPreservesCodeBlockVerbatim() {
        String markdown = "```java\nString x = a_b * c;\n#not heading\n[x](url)\n```\n后面**加粗**";
        assertEquals("String x = a_b * c;\n#not heading\n[x](url)\n后面加粗",
                AiMarkdownStreamCleaner.cleanSingleFragment(markdown));

        String tilde = "~~~python\n# keep\na_b = 2 * 3\n~~~\n结束";
        assertEquals("# keep\na_b = 2 * 3\n结束",
                AiMarkdownStreamCleaner.cleanSingleFragment(tilde));
    }

    // ==================== 流式 / 跨分片状态 ====================

    @Test
    void keepsStateAcrossFragments() {
        List<String> fragments = List.of("**加", "粗**和后", "`co", "de`以及\n# 标", "题");
        String result = cleanFragments(fragments);
        assertEquals("加粗和后code以及\n标题", result);
    }

    @Test
    void quoteSpanningFragmentsStaysProtected() {
        List<String> fragments = List.of("他说\"**不", "要清洗**和[链接](url)", "\"后面**去粗**");
        assertEquals("他说\"**不要清洗**和[链接](url)\"后面去粗", cleanFragments(fragments));
    }

    @Test
    void linkAndFenceSpanningFragmentsAreHandled() {
        List<String> linkFragments = List.of("看这里[链", "接文本](https://exa", "mple.com/a_(b))结束");
        assertEquals("看这里链接文本结束", cleanFragments(linkFragments));

        List<String> fenceFragments = List.of("前\n``", "`java\nString a_b = 1;\n``", "`\n后**去粗**");
        assertEquals("前\nString a_b = 1;\n后去粗", cleanFragments(fenceFragments));
    }

    @Test
    void charByCharFragmentsMatchSingleShotForMixedDocument() {
        String doc = "# 标题\n\n这是**加粗**和*斜体*，链接[文本](https://a.com/a_(b))，图片![alt](u.png)。\n"
                + "> 引用\n- 项一\n- 项二\n1. 有序\n`user_id` 和 2 * 3\n"
                + "\"**保护** [链接](url)\"\n"
                + "```java\nString x = a_b * c;\n#not\n[x](url)\n```\n"
                + "后面**加粗**\n---\n结束";
        String single = AiMarkdownStreamCleaner.cleanSingleFragment(doc);
        List<String> chars = new ArrayList<>();
        for (int i = 0; i < doc.length(); i++) {
            chars.add(String.valueOf(doc.charAt(i)));
        }
        assertEquals(single, cleanFragments(chars));
    }

    @Test
    void fluxCreatesIndependentStatePerSubscription() {
        Flux<String> source = Flux.just("**加", "粗**");
        Flux<String> cleaned = AiMarkdownStreamCleaner.cleanMarkdownFlux(source);
        assertEquals("加粗", String.join("", cleaned.collectList().block()));
        assertEquals("加粗", String.join("", cleaned.collectList().block()));
    }

    @Test
    void handlesNullAndEmptyInput() {
        assertEquals("", AiMarkdownStreamCleaner.cleanSingleFragment(null));
        assertEquals("", AiMarkdownStreamCleaner.cleanSingleFragment(""));
        AiMarkdownStreamCleaner.StreamCleaner cleaner = new AiMarkdownStreamCleaner.StreamCleaner();
        assertEquals("", cleaner.feed(null));
        assertEquals("", cleaner.feed(""));
        assertEquals("", cleaner.finish());
    }

    @Test
    void flushesPendingContentOnFinish() {
        AiMarkdownStreamCleaner.StreamCleaner cleaner = new AiMarkdownStreamCleaner.StreamCleaner();
        String first = cleaner.feed("数字 2 * ");
        String rest = cleaner.finish();
        // 此时未提供下一个字符，* 被当作普通文本保留，而不是被吞掉
        assertTrue((first + rest).contains("*"));
        assertEquals("末尾[未闭合", cleanFragments(List.of("末尾[未闭", "合")));
    }

    private static String cleanFragments(List<String> fragments) {
        String result = AiMarkdownStreamCleaner.cleanMarkdownFlux(Flux.fromIterable(fragments))
                .collectList()
                .block()
                .stream()
                .reduce("", String::concat);
        return result;
    }
}
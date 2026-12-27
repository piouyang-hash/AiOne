package org.myfx.controls.aione.AiService.utils;

import reactor.core.publisher.Flux;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;

/**
 * AI 流式输出 Markdown 清洗工具。
 *
 * <p>清洗目标：把常见 Markdown 标记去掉，保留可读正文；同时保护双引号内的内容和代码内容。</p>
 *
 * <p>明确语义：</p>
 * <ul>
 *     <li>双引号 {@code "..."} 内的内容原样保留（包括内部的 * _ [ ] 等符号），引号本身保留。</li>
 *     <li>行内代码反引号包裹的内容：去掉反引号，内部内容原样保留，不参与 Markdown 清洗。</li>
 *     <li>围栏代码块（三个反引号或三个波浪线）：去掉围栏行，代码内容原样保留。</li>
 *     <li>标题 #、引用 &gt;、无序列表（- + *）、有序列表 1. 去掉行首标记。</li>
 *     <li>链接 [文本](url) 保留文本；图片 ![alt](url) 保留 alt 文本。</li>
 *     <li>粗体/斜体/删除线标记（* _ ~ 成对标记）去掉；snake_case 下划线和乘法 2 * 3 保留。</li>
 *     <li>分割线 --- / *** / ___ 整行去掉。</li>
 *     <li>支持流式：同一个 {@link StreamCleaner} 实例跨分片维护状态，支持 Markdown 标记被切到两个分片。</li>
 * </ul>
 */
public class AiMarkdownStreamCleaner {

    private AiMarkdownStreamCleaner() {}

    /**
     * 处理流式 Flux，输入输出均为 Flux。每个订阅拥有独立的清洗状态。
     */
    public static Flux<String> cleanMarkdownFlux(Flux<String> source) {
        return Flux.defer(() -> {
            StreamCleaner cleaner = new StreamCleaner();
            Flux<String> body = source.map(cleaner::feed);
            Flux<String> tail = Flux.defer(() -> {
                String remaining = cleaner.finish();
                return (remaining == null || remaining.isEmpty()) ? Flux.empty() : Flux.just(remaining);
            });
            return body.concatWith(tail);
        });
    }

    /**
     * 清洗单个完整片段。适用于一次性字符串；流式场景请使用 {@link #cleanMarkdownFlux(Flux)}
     * 或持有同一个 {@link StreamCleaner} 实例。
     */
    public static String cleanSingleFragment(String rawText) {
        if (rawText == null || rawText.isEmpty()) {
            return "";
        }
        StreamCleaner cleaner = new StreamCleaner();
        return cleaner.feed(rawText) + cleaner.finish();
    }

    /**
     * 有状态的流式清洗器。同一个流必须复用同一个实例，不同流之间不能共用。
     */
    public static final class StreamCleaner {

        private final StringBuilder out = new StringBuilder();

        // ===== 代码块 =====
        private boolean inFence = false;
        private char fenceChar = 0;
        private int fenceLen = 0;
        private boolean fenceOpeningLine = false;
        private final StringBuilder fenceLineBuf = new StringBuilder();
        private boolean fenceCandidateLine = false;

        // ===== 行首块级标记 =====
        private boolean atLineStart = true;
        private final StringBuilder lineBuf = new StringBuilder();
        private boolean droppingPrefixSpaces = false;
        private boolean pendingQuoteSpace = false;
        private boolean hrCandidate = false;

        // ===== 保护状态 =====
        private boolean inQuote = false;
        private int inlineCodeTicks = 0;
        private int pendingCodeTicks = 0;
        private boolean pendingEscape = false;
        private boolean pendingBang = false;

        // ===== 行内强调标记（* _ ~）=====
        private final StringBuilder pendingMarkers = new StringBuilder();
        private char pendingMarkerChar = 0;

        // ===== 链接 / 图片缓冲 =====
        private LinkState linkState = LinkState.NONE;
        private final StringBuilder linkBuffer = new StringBuilder();
        private int linkBracketDepth = 0;
        private int linkParenDepth = 0;

        // ===== 其他状态 =====
        private char lastEmittedChar = '\n';

        private enum LinkState {
            NONE,
            TEXT,
            AFTER_TEXT_CLOSE,
            URL
        }

        public String feed(String chunk) {
            if (chunk == null || chunk.isEmpty()) {
                return "";
            }
            for (int i = 0; i < chunk.length(); i++) {
                char c = chunk.charAt(i);
                boolean reprocess = true;
                while (reprocess) {
                    reprocess = false;

                    if (inFence) {
                        handleFenceChar(c);
                        continue;
                    }

                    if (inlineCodeTicks > 0) {
                        if (c == '`') {
                            pendingCodeTicks++;
                            continue;
                        }
                        if (pendingCodeTicks > 0) {
                            if (pendingCodeTicks == inlineCodeTicks) {
                                inlineCodeTicks = 0;
                                pendingCodeTicks = 0;
                                reprocess = true;
                                continue;
                            }
                            appendRepeated('`', pendingCodeTicks);
                            pendingCodeTicks = 0;
                        }
                        appendChar(c);
                        continue;
                    }

                    if (inQuote) {
                        appendChar(c);
                        if (c == '"') {
                            inQuote = false;
                        }
                        continue;
                    }

                    if (pendingCodeTicks > 0) {
                        if (c == '`') {
                            pendingCodeTicks++;
                            continue;
                        }
                        inlineCodeTicks = pendingCodeTicks;
                        pendingCodeTicks = 0;
                        appendChar(c);
                        continue;
                    }

                    if (pendingEscape) {
                        pendingEscape = false;
                        appendChar(c);
                        continue;
                    }

                    if (pendingBang) {
                        pendingBang = false;
                        if (c == '[') {
                            startLink(true);
                            continue;
                        }
                        appendChar('!');
                        reprocess = true;
                        continue;
                    }

                    if (linkState != LinkState.NONE) {
                        handleLinkChar(c);
                        continue;
                    }

                    if (pendingQuoteSpace) {
                        pendingQuoteSpace = false;
                        if (c == ' ' || c == '\t') {
                            continue;
                        }
                        reprocess = true;
                        continue;
                    }

                    if (droppingPrefixSpaces) {
                        if (c == ' ' || c == '\t') {
                            continue;
                        }
                        droppingPrefixSpaces = false;
                        atLineStart = false;
                        reprocess = true;
                        continue;
                    }

                    if (atLineStart) {
                        handleLineStartChar(c);
                        continue;
                    }

                    handleNormalChar(c);
                }
            }
            return takeOutput();
        }

        public String finish() {
            if (inFence) {
                if (fenceOpeningLine) {
                    // 未遇到换行的开围栏行，直接丢弃内容
                } else if (fenceCandidateLine) {
                    appendRaw(fenceLineBuf.toString());
                }
                fenceLineBuf.setLength(0);
                fenceCandidateLine = false;
                inFence = false;
                fenceOpeningLine = false;
            }

            if (inlineCodeTicks > 0) {
                if (pendingCodeTicks > 0 && pendingCodeTicks != inlineCodeTicks) {
                    appendRepeated('`', pendingCodeTicks);
                }
                inlineCodeTicks = 0;
                pendingCodeTicks = 0;
            } else {
                pendingCodeTicks = 0;
            }

            if (pendingEscape) {
                pendingEscape = false;
                appendChar('\\');
            }
            if (pendingBang) {
                pendingBang = false;
                appendChar('!');
            }
            if (linkState != LinkState.NONE) {
                appendRaw(linkBuffer.toString());
                linkBuffer.setLength(0);
                linkState = LinkState.NONE;
                linkBracketDepth = 0;
                linkParenDepth = 0;
            }
            if (lineBuf.length() > 0) {
                if (isHorizontalRule(lineBuf.toString()) || isHeadingOnly(lineBuf.toString())) {
                    lineBuf.setLength(0);
                } else {
                    flushLineBufAsInline();
                }
            }
            flushPendingMarkers((char) 0);
            return takeOutput();
        }

        // ==================== 行首块级处理 ====================

        private void handleLineStartChar(char c) {
            if (c == '\n') {
                if (lineBuf.length() > 0) {
                    String buf = lineBuf.toString();
                    if (isHorizontalRule(buf)) {
                        // 分割线整行去掉，换行也去掉，避免留下空白行
                        lineBuf.setLength(0);
                        hrCandidate = false;
                        atLineStart = true;
                        return;
                    }
                    if (isHeadingOnly(buf)) {
                        lineBuf.setLength(0);
                    } else {
                        flushLineBufAsInline();
                    }
                }
                appendChar('\n');
                atLineStart = true;
                return;
            }

            if (c == ' ' || c == '\t') {
                if (lineBuf.length() == 0) {
                    // 行首缩进不输出（代码块由围栏保护）
                    return;
                }
                // lineBuf 非空时，空格可能是块级标记的一部分，交给下面的分支处理
            }

            if (lineBuf.length() == 0) {
                if (c == '>') {
                    pendingQuoteSpace = true;
                    atLineStart = true;
                    return;
                }
                if (isBlockMarkerStarter(c)) {
                    lineBuf.append(c);
                    if (c == '-') {
                        hrCandidate = true;
                    }
                    return;
                }
                atLineStart = false;
                handleNormalChar(c);
                return;
            }

            char first = lineBuf.charAt(0);

            if (first == '#') {
                if (c == '#' && lineBuf.length() < 7) {
                    lineBuf.append(c);
                    return;
                }
                if ((c == ' ' || c == '\t') && lineBuf.length() <= 6) {
                    lineBuf.setLength(0);
                    droppingPrefixSpaces = true;
                    atLineStart = false;
                    return;
                }
                flushLineBufAsInline();
                atLineStart = false;
                handleNormalChar(c);
                return;
            }

            if (Character.isDigit(first)) {
                boolean allDigits = isAllDigits(lineBuf.toString());
                boolean olAwaitSpace = lineBuf.length() >= 2
                        && (lineBuf.charAt(lineBuf.length() - 1) == '.' || lineBuf.charAt(lineBuf.length() - 1) == ')')
                        && isAllDigits(lineBuf.substring(0, lineBuf.length() - 1));
                if (allDigits && Character.isDigit(c) && lineBuf.length() < 10) {
                    lineBuf.append(c);
                    return;
                }
                if (allDigits && (c == '.' || c == ')')) {
                    lineBuf.append(c);
                    return;
                }
                if (olAwaitSpace && (c == ' ' || c == '\t')) {
                    lineBuf.setLength(0);
                    droppingPrefixSpaces = true;
                    atLineStart = false;
                    return;
                }
                flushLineBufAsInline();
                atLineStart = false;
                handleNormalChar(c);
                return;
            }

            if (first == '-') {
                if (lineBuf.length() == 1 && (c == ' ' || c == '\t')) {
                    // 可能是无序列表 "- "，也可能是带空格的 " - - -" 分割线，先缓冲区分
                    lineBuf.append(c);
                    hrCandidate = true;
                    return;
                }
                if (hrCandidate && (c == '-' || c == ' ' || c == '\t')) {
                    lineBuf.append(c);
                    return;
                }
                if (hrCandidate) {
                    String buf = lineBuf.toString();
                    lineBuf.setLength(0);
                    hrCandidate = false;
                    if (!isSingleMarkerPrefix(buf, '-')) {
                        flushLineBufAsInline(buf);
                    }
                    atLineStart = false;
                    handleNormalChar(c);
                    return;
                }
                if (c == '-' && lineBuf.length() < 32) {
                    lineBuf.append(c);
                    hrCandidate = true;
                    return;
                }
                flushLineBufAsInline();
                atLineStart = false;
                handleNormalChar(c);
                return;
            }

            if (first == '+') {
                if (lineBuf.length() == 1 && (c == ' ' || c == '\t')) {
                    lineBuf.setLength(0);
                    droppingPrefixSpaces = true;
                    atLineStart = false;
                    return;
                }
                flushLineBufAsInline();
                atLineStart = false;
                handleNormalChar(c);
                return;
            }

            if (first == '*') {
                if (lineBuf.length() == 1 && (c == ' ' || c == '\t')) {
                    // 可能是无序列表 "* "，也可能是带空格的 "* * *" 分割线，先缓冲区分
                    lineBuf.append(c);
                    hrCandidate = true;
                    return;
                }
                if (hrCandidate && (c == '*' || c == ' ' || c == '\t')) {
                    lineBuf.append(c);
                    return;
                }
                if (hrCandidate) {
                    String buf = lineBuf.toString();
                    lineBuf.setLength(0);
                    hrCandidate = false;
                    if (!isSingleMarkerPrefix(buf, '*')) {
                        flushLineBufAsInline(buf);
                    }
                    atLineStart = false;
                    handleNormalChar(c);
                    return;
                }
                if (c == '*') {
                    lineBuf.append(c);
                    return;
                }
                flushLineBufAsInline();
                atLineStart = false;
                handleNormalChar(c);
                return;
            }

            if (first == '_') {
                if (c == '_' && lineBuf.length() < 32) {
                    lineBuf.append(c);
                    hrCandidate = true;
                    return;
                }
                if (hrCandidate && (c == ' ' || c == '\t')) {
                    lineBuf.append(c);
                    return;
                }
                hrCandidate = false;
                flushLineBufAsInline();
                atLineStart = false;
                handleNormalChar(c);
                return;
            }

            if (first == '~' || first == '`') {
                if (c == first) {
                    lineBuf.append(c);
                    if (lineBuf.length() >= 3) {
                        enterFence(first, lineBuf.length());
                        lineBuf.setLength(0);
                    }
                    return;
                }
                if (first == '~') {
                    flushLineBufAsInline();
                    atLineStart = false;
                    handleNormalChar(c);
                    return;
                }
                // 少于 3 个反引号，作为行内代码起始
                pendingCodeTicks = lineBuf.length();
                lineBuf.setLength(0);
                atLineStart = false;
                if (c == '`') {
                    pendingCodeTicks++;
                } else {
                    inlineCodeTicks = pendingCodeTicks;
                    pendingCodeTicks = 0;
                    appendChar(c);
                }
                return;
            }

            flushLineBufAsInline();
            atLineStart = false;
            handleNormalChar(c);
        }

        private boolean isBlockMarkerStarter(char c) {
            return c == '#' || c == '-' || c == '+' || c == '*' || c == '_' || c == '~' || c == '`' || Character.isDigit(c);
        }

        private void flushLineBufAsInline() {
            if (lineBuf.length() == 0) {
                return;
            }
            String s = lineBuf.toString();
            lineBuf.setLength(0);
            hrCandidate = false;
            flushLineBufAsInline(s);
        }

        private void flushLineBufAsInline(String s) {
            if (s == null || s.isEmpty()) {
                return;
            }
            for (int i = 0; i < s.length(); i++) {
                handleNormalChar(s.charAt(i));
            }
        }

        private static boolean isSingleMarkerPrefix(String s, char marker) {
            if (s.isEmpty() || s.charAt(0) != marker) {
                return false;
            }
            for (int i = 1; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c != ' ' && c != '\t') {
                    return false;
                }
            }
            return true;
        }

        private void enterFence(char ch, int len) {
            inFence = true;
            fenceChar = ch;
            fenceLen = len;
            fenceOpeningLine = true;
            fenceCandidateLine = false;
            fenceLineBuf.setLength(0);
            atLineStart = false;
        }

        // ==================== 围栏代码块 ====================

        private void handleFenceChar(char c) {
            if (fenceOpeningLine) {
                if (c == '\n') {
                    fenceOpeningLine = false;
                    atLineStart = true;
                }
                return;
            }

            if (atLineStart) {
                if (!fenceCandidateLine) {
                    if (c == ' ' || c == '\t') {
                        fenceLineBuf.append(c);
                        return;
                    }
                    if (c == fenceChar) {
                        fenceCandidateLine = true;
                        fenceLineBuf.append(c);
                        return;
                    }
                    appendRaw(fenceLineBuf.toString());
                    fenceLineBuf.setLength(0);
                    appendFenceContentChar(c);
                    return;
                }
                if (c == fenceChar || c == ' ' || c == '\t') {
                    fenceLineBuf.append(c);
                    return;
                }
                if (c == '\n') {
                    if (isClosingFenceLine(fenceLineBuf.toString())) {
                        fenceLineBuf.setLength(0);
                        fenceCandidateLine = false;
                        inFence = false;
                        atLineStart = true;
                        return;
                    }
                    appendRaw(fenceLineBuf.toString());
                    fenceLineBuf.setLength(0);
                    fenceCandidateLine = false;
                    appendChar('\n');
                    atLineStart = true;
                    return;
                }
                appendRaw(fenceLineBuf.toString());
                fenceLineBuf.setLength(0);
                fenceCandidateLine = false;
                appendFenceContentChar(c);
                return;
            }

            appendFenceContentChar(c);
        }

        private void appendFenceContentChar(char c) {
            appendChar(c);
            if (c == '\n') {
                atLineStart = true;
            } else {
                atLineStart = false;
            }
        }

        private boolean isClosingFenceLine(String line) {
            int i = 0;
            while (i < line.length() && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) {
                i++;
            }
            int count = 0;
            while (i < line.length() && line.charAt(i) == fenceChar) {
                count++;
                i++;
            }
            if (count < fenceLen) {
                return false;
            }
            while (i < line.length()) {
                char c = line.charAt(i);
                if (c != ' ' && c != '\t') {
                    return false;
                }
                i++;
            }
            return true;
        }

        // ==================== 正常行内处理 ====================

        private void handleNormalChar(char c) {
            if (pendingMarkers.length() > 0 && c != pendingMarkerChar) {
                flushPendingMarkers(c);
            }

            if (c == '\n') {
                flushPendingMarkers('\n');
                appendChar('\n');
                atLineStart = true;
                lineBuf.setLength(0);
                droppingPrefixSpaces = false;
                pendingQuoteSpace = false;
                return;
            }

            if (c == '"') {
                flushPendingMarkers('"');
                appendChar('"');
                inQuote = true;
                return;
            }

            if (c == '\\') {
                flushPendingMarkers('\\');
                pendingEscape = true;
                return;
            }

            if (c == '`') {
                flushPendingMarkers('`');
                pendingCodeTicks++;
                return;
            }

            if (c == '!') {
                flushPendingMarkers('!');
                pendingBang = true;
                return;
            }

            if (c == '[') {
                flushPendingMarkers('[');
                startLink(false);
                return;
            }

            if (c == '*' || c == '_' || c == '~') {
                if (pendingMarkers.length() == 0) {
                    pendingMarkerChar = c;
                    pendingMarkers.append(c);
                } else if (pendingMarkerChar == c) {
                    pendingMarkers.append(c);
                } else {
                    flushPendingMarkers(c);
                    pendingMarkerChar = c;
                    pendingMarkers.append(c);
                }
                return;
            }

            appendChar(c);
        }

        private void flushPendingMarkers(char nextChar) {
            if (pendingMarkers.length() == 0) {
                return;
            }
            int count = pendingMarkers.length();
            char marker = pendingMarkerChar;
            pendingMarkers.setLength(0);
            pendingMarkerChar = 0;
            if (shouldKeepMarker(marker, count, lastEmittedChar, nextChar)) {
                appendRepeated(marker, count);
            }
        }

        private boolean shouldKeepMarker(char marker, int count, char prev, char next) {
            if (marker == '~') {
                return count < 2;
            }
            if (marker == '_') {
                if (count > 1) {
                    return isAsciiAlnum(prev) && isAsciiAlnum(next);
                }
                return isAsciiAlnum(prev) || isAsciiAlnum(next);
            }
            if (marker == '*') {
                if (count > 1) {
                    return false;
                }
                boolean prevBlank = isSpaceOrBoundary(prev);
                boolean nextBlank = isSpaceOrBoundary(next);
                if (prevBlank && nextBlank) {
                    return true;
                }
                return isAsciiAlnum(prev) && isAsciiAlnum(next);
            }
            return true;
        }

        // ==================== 链接 / 图片 ====================

        private void startLink(boolean image) {
            linkState = LinkState.TEXT;
            linkBuffer.setLength(0);
            if (image) {
                linkBuffer.append("![");
            } else {
                linkBuffer.append('[');
            }
            linkBracketDepth = 1;
            linkParenDepth = 0;
        }

        private void handleLinkChar(char c) {
            if (linkState == LinkState.TEXT) {
                linkBuffer.append(c);
                if (c == '[') {
                    linkBracketDepth++;
                } else if (c == ']') {
                    linkBracketDepth--;
                    if (linkBracketDepth == 0) {
                        linkState = LinkState.AFTER_TEXT_CLOSE;
                    }
                } else if (c == '\n') {
                    flushLinkBufferAsLiteral();
                }
                if (linkBuffer.length() > 1024) {
                    flushLinkBufferAsLiteral();
                }
                return;
            }

            if (linkState == LinkState.AFTER_TEXT_CLOSE) {
                if (c == '(') {
                    linkState = LinkState.URL;
                    linkBuffer.append(c);
                    linkParenDepth = 1;
                    return;
                }
                flushLinkBufferAsLiteral();
                handleNormalChar(c);
                return;
            }

            // URL 状态
            linkBuffer.append(c);
            if (c == '(') {
                linkParenDepth++;
            } else if (c == ')') {
                linkParenDepth--;
                if (linkParenDepth == 0) {
                    completeLink();
                }
            } else if (c == '\n') {
                flushLinkBufferAsLiteral();
            }
            if (linkBuffer.length() > 2048) {
                flushLinkBufferAsLiteral();
            }
        }

        private void completeLink() {
            String raw = linkBuffer.toString();
            linkBuffer.setLength(0);
            linkState = LinkState.NONE;
            linkBracketDepth = 0;
            linkParenDepth = 0;

            int open = raw.indexOf('[');
            int close = findMatchingBracket(raw, open);
            String label = (open >= 0 && close > open) ? raw.substring(open + 1, close) : "";
            StringBuilder cleanedLabel = new StringBuilder();
            for (int i = 0; i < label.length(); i++) {
                char ch = label.charAt(i);
                if (ch != '*' && ch != '_' && ch != '~') {
                    cleanedLabel.append(ch);
                }
            }
            appendRaw(cleanedLabel.toString());
        }

        private int findMatchingBracket(String raw, int open) {
            if (open < 0) {
                return -1;
            }
            int depth = 0;
            for (int i = open; i < raw.length(); i++) {
                char ch = raw.charAt(i);
                if (ch == '[') {
                    depth++;
                } else if (ch == ']') {
                    depth--;
                    if (depth == 0) {
                        return i;
                    }
                }
            }
            return -1;
        }

        private void flushLinkBufferAsLiteral() {
            String raw = linkBuffer.toString();
            linkBuffer.setLength(0);
            linkState = LinkState.NONE;
            linkBracketDepth = 0;
            linkParenDepth = 0;
            appendRaw(raw);
        }

        // ==================== 输出辅助 ====================

        private void appendChar(char c) {
            out.append(c);
            lastEmittedChar = c;
        }

        private void appendRepeated(char c, int count) {
            for (int i = 0; i < count; i++) {
                out.append(c);
            }
            lastEmittedChar = c;
        }

        private void appendRaw(String s) {
            if (s == null || s.isEmpty()) {
                return;
            }
            out.append(s);
            lastEmittedChar = s.charAt(s.length() - 1);
        }

        private String takeOutput() {
            if (out.length() == 0) {
                return "";
            }
            String s = out.toString();
            out.setLength(0);
            return s;
        }

        private static boolean isHorizontalRule(String line) {
            String s = line.trim();
            if (s.length() < 3) {
                return false;
            }
            char first = s.charAt(0);
            if (first != '-' && first != '*' && first != '_') {
                return false;
            }
            int count = 0;
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == first) {
                    count++;
                } else if (c != ' ' && c != '\t') {
                    return false;
                }
            }
            return count >= 3;
        }

        private static boolean isHeadingOnly(String line) {
            String s = line.trim();
            if (s.isEmpty() || s.length() > 6) {
                return false;
            }
            for (int i = 0; i < s.length(); i++) {
                if (s.charAt(i) != '#') {
                    return false;
                }
            }
            return true;
        }

        private static boolean isAllDigits(String s) {
            if (s.isEmpty()) {
                return false;
            }
            for (int i = 0; i < s.length(); i++) {
                if (!Character.isDigit(s.charAt(i))) {
                    return false;
                }
            }
            return true;
        }

        private static boolean isAsciiAlnum(char c) {
            return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
        }

        private static boolean isAsciiDigit(char c) {
            return c >= '0' && c <= '9';
        }

        private static boolean isSpaceOrBoundary(char c) {
            return c == 0 || Character.isWhitespace(c);
        }
    }

    // ====================== 测试入口：读取 resources/markdown.txt ======================
    static void main(String[] args) {
        Flux<String> aiStream = readFileToFlux("markdown.txt");
        Flux<String> resultStream = cleanMarkdownFlux(aiStream);
        resultStream.subscribe(System.out::print);
    }

    private static Flux<String> readFileToFlux(String fileName) {
        return Flux.using(
                () -> {
                    InputStream is = AiMarkdownStreamCleaner.class.getClassLoader().getResourceAsStream(fileName);
                    if (is == null) {
                        throw new RuntimeException("资源文件 " + fileName + " 未找到，请检查 src/main/resources 目录");
                    }
                    return new BufferedReader(new InputStreamReader(is));
                },
                reader -> Flux.fromIterable(() -> reader.lines().iterator()),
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
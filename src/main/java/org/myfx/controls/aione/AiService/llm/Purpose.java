package org.myfx.controls.aione.AiService.llm;

/**
 * 模型用途：业务层只按用途取模型，不感知背后的通道（爬虫 / Key / 本地）、模型名、地址。
 */
public enum Purpose {

    /** 主回复 */
    MAIN_CHAT("main"),
    /** 总结小模型 */
    SUMMARY("summary"),
    /** 工具调用 */
    TOOL_CALL("tool"),
    /** 测试 */
    TEST("test");

    private final String alias;

    Purpose(String alias) {
        this.alias = alias;
    }

    public String alias() {
        return alias;
    }
}
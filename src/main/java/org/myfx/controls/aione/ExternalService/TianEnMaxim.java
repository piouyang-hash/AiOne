package org.myfx.controls.aione.ExternalService;

import lombok.Data;

/**
 * 英语美句实体（适配enmaxim接口返回）
 */
@Data
public class TianEnMaxim {
    // 英文句子
    private String en;
    // 中文翻译
    private String zh;
}
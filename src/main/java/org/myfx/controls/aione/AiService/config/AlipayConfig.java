package org.myfx.controls.aione.AiService.config;

public class AlipayConfig {

    // ================== 你的沙箱环境固定配置 ==================
    // 沙箱网关（用你后台的正确地址，别用旧的！）
    public static final String GATEWAY_URL = "https://openapi-sandbox.dl.alipaydev.com/gateway.do";
    // 你的沙箱APPID（固定）
    public static final String APP_ID = "9021000163628874";

    // ========== 你自己填写的密钥 ==========
    // 应用私钥（必须是 PKCS8 格式）
    public static final String APP_PRIVATE_KEY = "your_redacted_secret";
    // 支付宝公钥（沙箱后台复制）
    public static final String ALIPAY_PUBLIC_KEY = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAoto9vSKU8+eHL/bhqJHqZrTNO50e9dbuF0tQTjnJKRaUKgVZrMVwJR1F+V5M/34Ix8E/Az1nKwGMyBk8nuEn0/cr7yBOYvNMgbCbHipXeGcNpNqslsuQymEN72MsCtD4ABR3t5np8RF0NM2LfLPbzU6r5NgYRt/QiEkj6/QPt/hP6r7JFp9YGcx3c4gSZXwd4us5wT9M3g8oQ0F9MB86dKtrz3e/4PimeiNY0LrafGvOHdZDqVVjoDhPK1RJLfGP+F+L5yrmefFYuZyw4C1okFMTq9rWWzuUXOnHYt6J9qkoIAOo+FmsWEo6/choWRNiFQfur7czbxAb1K8Hz82TsQIDAQAB";

    // 固定参数，不用改
    public static final String FORMAT = "JSON";
    public static final String CHARSET = "UTF-8";
    public static final String SIGN_TYPE = "RSA2";

    // 支付成功 → 跳转到 B 站（测试跳转用）
    public static final String RETURN_URL = "https://www.bilibili.com/";
    // 异步通知地址暂时不改，不影响测试
    public static final String NOTIFY_URL = "https://festivity-humid-hurdle.ngrok-free.dev/alipay/notify";
}
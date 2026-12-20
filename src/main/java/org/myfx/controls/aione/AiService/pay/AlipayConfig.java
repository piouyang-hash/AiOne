package org.myfx.controls.aione.AiService.pay;

import com.alipay.api.AlipayClient;
import com.alipay.api.DefaultAlipayClient;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 支付宝沙箱配置（原 AiService.config.AlipayConfig + AlipayBeanConfig 合并，挪出 AI 配置包）。
 */
@Getter
@Configuration
public class AlipayConfig {

    /** 沙箱网关地址 */
    @Value("${alipay.gateway-url}")
    private String gatewayUrl;

    /** 沙箱应用 APPID */
    @Value("${alipay.app-id}")
    private String appId;

    /** 应用私钥（PKCS8 格式） */
    @Value("${alipay.app-private-key}")
    private String appPrivateKey;

    /** 支付宝公钥 */
    @Value("${alipay.alipay-public-key}")
    private String alipayPublicKey;

    /** 返回数据格式 */
    @Value("${alipay.format}")
    private String format;

    /** 编码格式 */
    @Value("${alipay.charset}")
    private String charset;

    /** 签名类型 */
    @Value("${alipay.sign-type}")
    private String signType;

    /** 支付成功同步跳转地址 */
    @Value("${alipay.return-url}")
    private String returnUrl;

    /** 支付异步通知地址 */
    @Value("${alipay.notify-url}")
    private String notifyUrl;

    /** 交给 Spring 管理的支付宝客户端 */
    @Bean
    public AlipayClient alipayClient() {
        return new DefaultAlipayClient(
                gatewayUrl,
                appId,
                appPrivateKey,
                format,
                charset,
                alipayPublicKey,
                signType
        );
    }
}
package org.myfx.controls.aione.AiService.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * 星辰 MaaS Spark-X2.6 配置
 * <p>
 * 先用 RestClient 直接调 HTTP 接口测试，跑通后再考虑集成进 Spring AI ChatClient 体系。
 */
@Configuration
public class SparkX26Config {

    @Value("${xinghuo.maas.base-url}")
    private String baseUrl;

    @Value("${xinghuo.maas.api-key}")
    private String apiKey;

    @Value("${xinghuo.maas.model}")
    private String model;

    @Bean("sparkX26RestClient")
    public RestClient sparkX26RestClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(30000);
        factory.setReadTimeout(120000);

        return RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("Authorization", "Bearer " + apiKey)
                .defaultHeader("Content-Type", "application/json")
                .requestFactory(factory)
                .build();
    }

    @Bean("sparkX26ModelName")
    public String sparkX26ModelName() {
        return model;
    }
}

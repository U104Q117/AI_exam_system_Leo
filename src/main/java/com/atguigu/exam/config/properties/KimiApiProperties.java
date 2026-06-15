package com.atguigu.exam.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 呼叫AI API配置類
 */
@Data
@ConfigurationProperties(prefix = "kimi.api")
public class KimiApiProperties {
    private String baseUrl;
    private String apiKey;
    private String model;
    private Double temperature;
    private Integer maxTokens;


}

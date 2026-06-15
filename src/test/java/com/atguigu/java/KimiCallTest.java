package com.atguigu.java;

import com.atguigu.exam.AdminWebApplication;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.net.HttpHeaders;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.WebClient;

import javax.swing.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@SpringBootTest(classes = AdminWebApplication.class)
public class KimiCallTest {

    //1. 創建一個webClient網路請求對象


    private String apiKey = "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";

    private String kimiBaseUrl = "https://integrate.api.nvidia.com/v1";

    //初始化WebClient
    private final WebClient webClient = WebClient.builder()
            .baseUrl(kimiBaseUrl + "/chat/completions")
            .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            .defaultHeader("Authorization", "Bearer " + apiKey)
            .build();


    @Test
    public void testKimiCall() throws JsonProcessingException {
        Map<String, Object> requestBody = new HashMap<>();
        //deepseek deepseek-ai/deepseek-v4-pro
        //kimi moonshotai/kimi-k2.6
        //GLM z-ai/glm-5.1

        requestBody.put("model", "deepseek-ai/deepseek-v4-pro");
        requestBody.put("temperature", 0.3);

        List<Map<String, Object>> messages = new ArrayList<>();
        Map<String, Object> systemMessage = new HashMap<>();
        systemMessage.put("role", "system");
        systemMessage.put("content", "你是Kimi,幫我測試一下你是否有收到我的請求,給我個可愛的回答");
        messages.add(systemMessage);
        Map<String, Object> userMessage = new HashMap<>();
        userMessage.put("role", "user");
        userMessage.put("content", "妳好,我是Leo,請問1=1等於幾?,2x2等於幾?");
        messages.add(userMessage);

        requestBody.put("messages", messages);
//2.定義發起網路kimi模型網路請求方法
        String response = webClient
                .post()
                .bodyValue(requestBody) //請求體的內容,會轉化成json
                .retrieve() //準備好了 可以發送了
                .bodyToMono(String.class)
                .block();//同步獲取結果,發起網路請求,獲取結果之前,代碼需要阻塞

//        System.out.println(response);
        ObjectMapper objectMapper = new ObjectMapper();
        JsonNode jsonNode = objectMapper.readTree(response);
        JsonNode choices = jsonNode.get("choices");
        JsonNode result = choices.get(0);
        JsonNode messageNode = result.get("message");
        String content = messageNode.get("content").asText();
        System.out.println("content=" + content);
    }
}


//        String requestBody = """
//            {
//                "model": "moonshot-ai/kimi-k2.5",
//                "messages": [
//                    {"role": "user", "content": "你好，請介紹一下你自己"}
//                ],
//                "max_tokens": 1024
//            }
//            """;
//
//        String response = webClient.post()
//                .bodyValue(requestBody)
//                .retrieve()
//                .bodyToMono(String.class)
//                .block();
//
//        System.out.println(response);
//    }

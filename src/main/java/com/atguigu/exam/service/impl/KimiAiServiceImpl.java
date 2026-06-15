package com.atguigu.exam.service.impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.atguigu.exam.config.properties.KimiApiProperties;
import com.atguigu.exam.entity.Question;
import com.atguigu.exam.service.KimiAiService;
import com.atguigu.exam.vo.AiGenerateRequestVo;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.*;

/**
 * Kimi AI服务实现类
 * 调用Kimi API智能生成题目
 */
@Slf4j
@Service
public class KimiAiServiceImpl implements KimiAiService {

    @Autowired
    private WebClient webClient;
    @Autowired
    private KimiApiProperties kimiApiProperties;


    /**
     * 構建發送給ai的提示詞
     */
    public String buildPrompt(AiGenerateRequestVo request) {
        StringBuilder prompt = new StringBuilder();

        prompt.append("請為我生成").append(request.getCount()).append("道關於【")
                .append(request.getTopic()).append("】的题目。\n\n");

        prompt.append("要求：\n");

        // 题目類型要求
        if (request.getTypes() != null && !request.getTypes().isEmpty()) {
            List<String> typeList = Arrays.asList(request.getTypes().split(","));
            prompt.append("- 题目類型：");
            for (String type : typeList) {
                switch (type.trim()) {
                    case "CHOICE":
                        prompt.append("選擇題");
                        if (request.getIncludeMultiple() != null && request.getIncludeMultiple()) {
                            prompt.append("(包含多選和單選)");
                        }
                        prompt.append(" ");
                        break;
                    case "JUDGE":
                        prompt.append("判断题（**重要：確保正確答案和錯誤答案的數量保持大致平衡，不要全部都是正確或錯誤**） ");
                        break;
                    case "TEXT":
                        prompt.append("簡答題");
                        break;
                }
            }
            prompt.append("\n");
        }

        // 难度要求
        if (request.getDifficulty() != null) {
            String difficultyText = switch (request.getDifficulty()) {
                case "EASY" -> "簡單";
                case "MEDIUM" -> "中等";
                case "HARD" -> "困難";
                default -> "中等";
            };
            prompt.append("- 難度等級：").append(difficultyText).append("\n");
        }

        // 额外要求
        if (request.getRequirements() != null && !request.getRequirements().isEmpty()) {
            prompt.append("- 特殊要求：").append(request.getRequirements()).append("\n");
        }

        // 判断题特别要求
        if (request.getTypes() != null && request.getTypes().contains("JUDGE")) {
            prompt.append("- **判断题特别要求**：\n");
            prompt.append("  * 确保生成的判断题中，正确答案(TRUE)和错误答案(FALSE)的数量盡量平衡\n");
            prompt.append("  * 不要所有判斷題都是正确的或都是錯誤的\n");
            prompt.append("  * 错误的陈述应该是常见的误解或容易混淆的概念\n");
            prompt.append("  * 正确的陈述应该是重要的基础知识点\n");
        }

        prompt.append("\n请嚴格按照以下JSON格式返回，不要包含任何其他文字：\n");
        prompt.append("```json\n");
        prompt.append("{\n");
        prompt.append("  \"questions\": [\n");
        prompt.append("    {\n");
        prompt.append("      \"title\": \"题目内容\",\n");
        prompt.append("      \"type\": \"CHOICE|JUDGE|TEXT\",\n");
        prompt.append("      \"multi\": true/false,\n");
        prompt.append("      \"difficulty\": \"EASY|MEDIUM|HARD\",\n");
        prompt.append("      \"score\": 5,\n");
        prompt.append("      \"choices\": [\n");
        prompt.append("        {\"content\": \"选项内容\", \"isCorrect\": true/false, \"sort\": 1}\n");
        prompt.append("      ],\n");
        prompt.append("      \"answer\": \"TRUE或FALSE(判断题專用)|文本答案(简答题專用)\",\n");
        prompt.append("      \"analysis\": \"题目解析\"\n");
        prompt.append("    }\n");
        prompt.append("  ]\n");
        prompt.append("}\n");
        prompt.append("```\n\n");

        prompt.append("注意：\n");
        prompt.append("1. 選擇题必须有choices数组，判断题和简答题设置answer字段\n");
        prompt.append("2. 多選題的multi字段设为true，單選題設為false\n");
        prompt.append("3. **判断题的answer字段只能是\"TRUE\"或\"FALSE\"，请确保答案分布合理**\n");
        prompt.append("4. 每道题都要有詳細的解析\n");
        prompt.append("5. 题目要有實際價值，贴近实际應用場景\n");
        prompt.append("6. 嚴格按照JSON格式返回，确保可以正确解析\n");

        // 如果只生成判断题，额外强调答案平衡
        if (request.getTypes() != null && request.getTypes().equals("JUDGE") && request.getCount() > 1) {
            prompt.append("7. **判断题答案分布要求**：在").append(request.getCount()).append("道判断题中，");
            int halfCount = request.getCount() / 2;
            if (request.getCount() % 2 == 0) {
                prompt.append("請生成").append(halfCount).append("道正确(TRUE)和").append(halfCount).append("道错误(FALSE)的题目");
            } else {
                prompt.append("請生成约").append(halfCount).append("-").append(halfCount + 1).append("道正确(TRUE)和约").append(halfCount).append("-").append(halfCount + 1).append("道错误(FALSE)的题目");
            }
        }

        return prompt.toString();
    }

    /**
     * 進行Kimi調用的時候,失敗了有3次機會!3次都失敗了,徹底失敗了
     * 調用成功
     * 調用失敗
     * 1.限速問題/api key沒有錢了[整個網路沒有問題]
     * 2.請求數據結構問題 整個網路沒有問題
     * 3.反饋的結果格式不對 沒有結果 整個網路沒有問題
     * 4.真的是網路有問題
     * 服務降級部份成功(批量插入題目)+失敗了重試 =for +try
     * <p>
     * 封裝請求kimi模型的方法
     *
     * @param prompt 提示詞
     * @return 模型反饋的結果
     */
    @Override
    public String callKimiAI(String prompt) throws InterruptedException {


        //1.構建重試代碼結構
        int maxTry = 3; //最多三次
        //凡是有降級服務或是失敗要繼續跑下去的程式
        //都是用一個for循環裡面try catch
        for (int i = 0; i <= maxTry; i++) {
            try {
                //2.webClient進行kimi調用
                Map<String, Object> requestBody = new HashMap<>();
                //deepseek deepseek-ai/deepseek-v4-pro
                //kimi moonshotai/kimi-k2.6
                //GLM z-ai/glm-5.1

                requestBody.put("model", kimiApiProperties.getModel());
                requestBody.put("temperature", kimiApiProperties.getTemperature());
                requestBody.put("max_tokens",kimiApiProperties.getMaxTokens());

                List<Map<String, Object>> messages = new ArrayList<>();

                Map<String, Object> userMessage = new HashMap<>();
                userMessage.put("role", "user");
                userMessage.put("content", prompt);
                messages.add(userMessage);

                requestBody.put("messages", messages);

                String response = webClient
                        .post()
                        .bodyValue(requestBody) //請求體的內容,會轉化成json
                        .retrieve() //準備好了 可以發送了
                        .bodyToMono(String.class)
                        .block();//同步獲取結果,發起網路請求,獲取結果之前,代碼需要阻塞
                //3.結果進行解析和處理(成功|失敗)
                //成功還是失敗,返回的都是object對象!
                //1.轉成jsonObject 2.判定裡面有沒有error的key 3.有 失敗 4.沒有 成功
                JSONObject resultObject = JSONObject.parseObject(response);
                if (resultObject.containsKey("error")) {
                    //請求失敗
                    String errorMessage = resultObject.getJSONObject("error").getString("message");
                    throw new Exception(errorMessage);
                }
                String content = resultObject.getJSONArray("choices").
                        getJSONObject(0).getJSONObject("message").getString("content");
                if(ObjectUtils.isEmpty(content)){
                    throw new Exception("返回結果結構正確,但返回數據為空!再次嘗試");

                }
                return content;
            } catch (Exception e) {
                //失敗
                //1.第幾次重試失敗了
                log.error("第{}次嘗試調用kimi模型失敗了!", i, e.getMessage());
                //0 i==maxTry 最後一次重試機會了,拋出異常即可
                if (i == maxTry) {
                    throw new RuntimeException("已經重試了%s次調用kimi的模型,但是依然沒有返回正確的結果".formatted(maxTry));
                }
                //2.建議線程休眠1秒(限速)
                Thread.sleep(1000);
            }

        }


        //循環中,沒有正確的結果返回,都是失敗!
        throw new RuntimeException("已經重試了%s次調用kimi的模型,但是依然沒有返回正確的結果".formatted(maxTry));
    }

    /**
     * 生成判斷簡答題的提示詞方法
     *
     * @param question
     * @param userAnswer
     * @param maxScore
     */

    /**
     * 构建判卷提示词
     */
    public String buildGradingPrompt(Question question, String userAnswer, Integer maxScore) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("你是一名专业的考试阅卷老师，请对以下题目进行判卷：\n\n");

        prompt.append("【题目信息】\n");
        prompt.append("题型：").append(getQuestionTypeText(question.getType())).append("\n");
        prompt.append("题目：").append(question.getTitle()).append("\n");
        prompt.append("标准答案：").append(question.getAnswer().getAnswer()).append("\n");
        prompt.append("满分：").append(maxScore).append("分\n\n");

        prompt.append("【学生答案】\n");
        prompt.append(userAnswer.trim().isEmpty() ? "（未作答）" : userAnswer).append("\n\n");

        prompt.append("【判卷要求】\n");
        if ("CHOICE".equals(question.getType()) || "JUDGE".equals(question.getType())) {
            prompt.append("- 客观题：答案完全正确得满分，答案错误得0分\n");
        } else if ("TEXT".equals(question.getType())) {
            prompt.append("- 主观题：根据答案的准确性、完整性、逻辑性进行评分\n");
            prompt.append("- 答案要点正确且完整：80-100%分数\n");
            prompt.append("- 答案基本正确但不够完整：60-80%分数\n");
            prompt.append("- 答案部分正确：30-60%分数\n");
            prompt.append("- 答案完全错误或未作答：0分\n");
        }

        prompt.append("\n请按以下JSON格式返回判卷结果：\n");
        prompt.append("{\n");
        prompt.append("  \"score\": 实际得分(整数),\n");
        prompt.append("  \"feedback\": \"具体的评价反馈(50字以内)\",\n");
        prompt.append("  \"reason\": \"扣分原因或得分依据(30字以内)\"\n");
        prompt.append("}");

        return prompt.toString();
    }

    /**
     * 獲取題目文本類型
     */
    private String getQuestionTypeText(String type) {
        Map<String, String> typeMap = new HashMap<>();
        typeMap.put("CHOICE", "選擇題");
        typeMap.put("JUDGE", "判斷題");
        typeMap.put("TEXT", "簡答題");
        return typeMap.getOrDefault(type, "未知題型");
    }

    /**
     * 構建考試總評提示詞
     */
    public String buildSummaryPrompt(Integer totalScore, Integer maxScore, Integer questionCount, Integer correctCount) {
        double percentage = (double) totalScore / maxScore * 100;

        StringBuilder prompt = new StringBuilder();
        prompt.append("你是一名资深的教育专家，请为学生的考试表现提供专业的总评和学习建议：\n\n");

        prompt.append("【考试成绩】\n");
        prompt.append("总得分：").append(totalScore).append("/").append(maxScore).append("分\n");
        prompt.append("得分率：").append(String.format("%.1f", percentage)).append("%\n");
        prompt.append("题目总数：").append(questionCount).append("道\n");
        prompt.append("答对题数：").append(correctCount).append("道\n\n");

        prompt.append("【要求】\n");
        prompt.append("请提供一份150字左右的考试总评，包括：\n");
        prompt.append("1. 对本次考试表现的客观评价\n");
        prompt.append("2. 指出优势和不足之处\n");
        prompt.append("3. 提供具体的学习建议和改进方向\n");
        prompt.append("4. 给予鼓励和激励\n\n");

        prompt.append("请直接返回总评内容，无需特殊格式：");

        return prompt.toString();
    }


}
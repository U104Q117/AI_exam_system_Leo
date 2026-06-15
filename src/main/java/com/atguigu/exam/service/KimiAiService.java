package com.atguigu.exam.service;


import com.atguigu.exam.entity.Question;
import com.atguigu.exam.vo.AiGenerateRequestVo;

/**
 * Kimi AI服務接口
 * 用于調用Kimi API生成题目
 */
public interface KimiAiService {

    String buildPrompt(AiGenerateRequestVo requestVo);

    /**
     * 封裝請求kimi模型的方法
     * @param prompt 提示詞
     * @return 模型反饋的結果
     */
    String callKimiAI(String prompt) throws InterruptedException;

    /**
     * 生成判斷簡答題的提示詞方法
     */
    String buildGradingPrompt(Question question, String userAnswer, Integer maxScore);

    /**
     * 生成考試點評提示詞的方法
     */
    String buildSummaryPrompt(Integer totalScore, Integer maxScore, Integer questionCount, Integer correctCount);

} 
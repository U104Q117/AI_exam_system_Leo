package com.atguigu.exam.service;

import com.atguigu.exam.entity.ExamRecord;
import com.atguigu.exam.vo.StartExamVo;
import com.atguigu.exam.vo.SubmitAnswerVo;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;

/**
 * 考试服务接口
 */
public interface ExamService extends IService<ExamRecord> {

    /**
     * 創建和保存考試紀錄業務(開始考試)
     * @param startExamVo
     * @return
     */
    ExamRecord saveExam(StartExamVo startExamVo);

    /**
     * 獲取考試詳情的業務
     */
    ExamRecord getExamRecodeDetail(Integer id);

    /**
     * 方法1.
     * 提交考試紀錄並且進行判斷調用
     */
    void submitExam(Integer examRecordId, List<SubmitAnswerVo> answers) throws InterruptedException;

    /**
     * AI智能判卷功能
     */
    ExamRecord graderExam(Integer examRecordId) throws InterruptedException;
}
 
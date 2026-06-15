package com.atguigu.exam.service;

import com.atguigu.exam.entity.ExamRecord;
import com.atguigu.exam.vo.ExamRankingVO;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;


import java.util.List;

/**
 * 考试记录Service接口
 * 定义考试记录相关的业务方法
 */
public interface ExamRecordService extends IService<ExamRecord> {

    /**
     * 考試紀錄分頁查詢
     */
    void pageExamRecords(Page<ExamRecord> examRecordPage, String studentName, Integer status, String startDate, String endDate);

    /**
     * 刪除考試紀錄
     */
    void removeExamRecordById(Integer id);

    /**
     * 查詢排行榜功能
     */
    List<ExamRankingVO> rankList(Integer paperId, Integer limit);
}
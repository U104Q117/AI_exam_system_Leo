package com.atguigu.exam.service.impl;

import com.atguigu.exam.entity.AnswerRecord;
import com.atguigu.exam.entity.ExamRecord;
import com.atguigu.exam.entity.Paper;
import com.atguigu.exam.mapper.AnswerRecordMapper;
import com.atguigu.exam.mapper.ExamRecordMapper;
import com.atguigu.exam.service.ExamRecordService;
import com.atguigu.exam.service.PaperService;
import com.atguigu.exam.vo.ExamRankingVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.CrossOrigin;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 考试记录Service实现类
 * 实现考试记录相关的业务逻辑
 */
@CrossOrigin
@Slf4j
@Service
public class ExamRecordServiceImpl extends ServiceImpl<ExamRecordMapper, ExamRecord> implements ExamRecordService {

    @Autowired
    private PaperService paperService;
    @Autowired
    private AnswerRecordMapper answerRecordMapper;
    @Autowired
    private ExamRecordMapper examRecordMapper;

    /**
     * 考試紀錄分頁查詢
     *
     * @param examRecordPage
     * @param studentName
     * @param status
     * @param startDate
     * @param endDate
     */
    @Override
    public void pageExamRecords(Page<ExamRecord> examRecordPage, String studentName, Integer status, String startDate, String endDate) {
        // 1.正常進行考試紀錄的單表的分頁查詢(多條件,動態條件)
        LambdaQueryWrapper<ExamRecord> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.like(!ObjectUtils.isEmpty(studentName), ExamRecord::getStudentName, studentName);
        if (!ObjectUtils.isEmpty(status)) {
            String strstatus = switch (status) {
                case 0 -> "進行中";
                case 1 -> "已完成";
                case 2 -> "以批閱";
                default -> null;
            };
            queryWrapper.eq(ExamRecord::getStatus, strstatus);
        }
        //開始時間,大於等於傳入的開始時間條件
        queryWrapper.ge(!ObjectUtils.isEmpty(startDate), ExamRecord::getStartTime, startDate);
        //結束時間
        queryWrapper.le(!ObjectUtils.isEmpty(endDate), ExamRecord::getEndTime, endDate);
        //對考試紀錄的單表的分頁查詢
        page(examRecordPage, queryWrapper);
        //2.查看考試紀錄下的所有試卷對象
        if (ObjectUtils.isEmpty(examRecordPage.getRecords())) {
            log.debug("考試紀錄為空,沒有必要繼續查詢對應的試卷信息!");
            return;

        }
        List<Integer> paperIds = examRecordPage.getRecords().stream().map(ExamRecord::getExamId).collect(Collectors.toList());
        List<Paper> papers = paperService.listByIds(paperIds);
        Map<Long, Paper> paperMap = papers.stream().collect(Collectors.toMap(Paper::getId, p -> p));
        //3.java代碼中將試卷對象一一賦值給考試紀錄對象即可
        examRecordPage.getRecords().forEach(e -> e.setPaper(paperMap.get(e.getExamId().longValue())));
    }

    @Override
    public void removeExamRecordById(Integer id) {
        //前置校驗 1.自身的狀態 以及其他的重要數據引用我們,我們無法刪除!
        ExamRecord examRecord = getById(id);
        if (examRecord == null) {
            log.debug("id={}已經被別人刪除了", id);
            return;
        }
        //自身狀態的校驗,進行中 不能刪除
        if ("进行中".equals(examRecord.getStatus())) {
            throw new RuntimeException("id=%s的考試紀錄狀態為:進行中 無法刪除".formatted(id));
        }
        //刪除自身
        removeById(id);
        //刪除子數據
        answerRecordMapper.delete(new LambdaQueryWrapper<AnswerRecord>().eq(AnswerRecord::getExamRecordId, id));

    }

    /**
     * 查詢排行榜功能
     *
     * @param paperId
     * @param limit
     */
    @Override
    public List<ExamRankingVO> rankList(Integer paperId, Integer limit) {
        List<ExamRankingVO> rankingVOS = examRecordMapper.queryRank(paperId, limit);
        return rankingVOS;
    }
}
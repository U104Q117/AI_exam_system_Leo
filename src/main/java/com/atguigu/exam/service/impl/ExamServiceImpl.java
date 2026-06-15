package com.atguigu.exam.service.impl;

import com.alibaba.fastjson.JSONObject;
import com.atguigu.exam.entity.AnswerRecord;
import com.atguigu.exam.entity.ExamRecord;
import com.atguigu.exam.entity.Paper;
import com.atguigu.exam.entity.Question;
import com.atguigu.exam.mapper.AnswerRecordMapper;
import com.atguigu.exam.mapper.ExamRecordMapper;
import com.atguigu.exam.service.*;
import com.atguigu.exam.vo.StartExamVo;
import com.atguigu.exam.vo.SubmitAnswerVo;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;


/**
 * 考试服务实现类
 */
@Service
@Slf4j
public class ExamServiceImpl extends ServiceImpl<ExamRecordMapper, ExamRecord> implements ExamService {

    @Autowired
    private PaperService paperService;

    @Autowired
    private AnswerRecordMapper answerRecordMapper;

    @Autowired
    private AnswerRecordService answerRecordService;

    @Autowired
    private KimiAiService kimiAiService;


    /**
     * 創建和保存考試紀錄業務(開始考試)
     *
     * @param startExamVo
     * @return
     */
    @Override
    public ExamRecord saveExam(StartExamVo startExamVo) {
        //1.檢驗考生是否存在正在進行中的考試
        LambdaQueryWrapper<ExamRecord> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(ExamRecord::getStudentName, startExamVo.getStudentName());
        //試卷id
        queryWrapper.eq(ExamRecord::getExamId, startExamVo.getPaperId());
        queryWrapper.eq(ExamRecord::getStatus, "进行中");
        ExamRecord examRecord = getOne(queryWrapper);
        if (examRecord != null) {
            log.debug("考生:{},在paperId:{}試卷中有存在正在進行的考試紀錄,直接返回對應的考試紀錄:{}"
                    , startExamVo.getStudentName(), startExamVo.getPaperId(), examRecord.getExamId());
            return examRecord;
        }
        //2.補全考試紀錄對象的屬性(進行中 已完成 已批閱)
        examRecord = new ExamRecord();
        examRecord.setExamId(startExamVo.getPaperId());//試卷id
        examRecord.setStudentName(startExamVo.getStudentName());
        examRecord.setStatus("进行中");
        examRecord.setStartTime(LocalDateTime.now());
        examRecord.setWindowSwitches(0);
        //3.進行考試紀錄對象保存
        save(examRecord);

        //4.返回對應的考試紀錄
        return examRecord;
    }

    /**
     * 獲取考試詳情的業務
     *
     * @param id
     */
    @Override
    public ExamRecord getExamRecodeDetail(Integer id) {
        //根據id查詢考試紀錄對象
        ExamRecord examRecord = getById(id);
        if (examRecord == null) {
            throw new RuntimeException("考試紀錄已經被刪除,請重新考試");
        }
        //再根據考試紀錄對象中的試卷對象id獲取試卷對象(試卷->題目->選項->答案->順序)
        Paper paper = paperService.getPaperById(examRecord.getExamId());
        examRecord.setPaper(paper);
        //根據考試紀錄id查詢對應的答題記錄集合
        LambdaQueryWrapper<AnswerRecord> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(AnswerRecord::getExamRecordId, id);
        //注意:答題記錄順序和試卷的題目順序相同,這樣,在展示試卷詳情也會按照 選擇題->判斷->簡答題
        List<AnswerRecord> answerRecords = answerRecordMapper.selectList(queryWrapper);
        if (!ObjectUtils.isEmpty(answerRecords)) {
            //1.按照試卷中的題目的順序給答題記錄排序
            //先獲取試卷中題目的id集合!
            List<Long> questionIds = paper.getQuestions().stream().map(Question::getId).collect(Collectors.toList());
            //根據考試紀錄對應題目id在題目集合中的順序進行排序
            answerRecords.sort((a1, a2) -> {
                int a1Index = questionIds.indexOf(a1.getQuestionId());
                int a2Index = questionIds.indexOf(a2.getQuestionId());
                return Integer.compare(a1Index, a2Index);
            });

            //2.裝到考試紀錄對象中
            examRecord.setAnswerRecords(answerRecords);
        }
        return examRecord;

    }

    /**
     * 方法1.
     * 提交考試紀錄並且進行判斷調用
     *
     * @param examRecordId
     * @param answers
     */
    @Override
    public void submitExam(Integer examRecordId, List<SubmitAnswerVo> answers) throws InterruptedException {
        //1.將集合轉成AnswerRecode對象集合
        if (!ObjectUtils.isEmpty(answers)) {
            List<AnswerRecord> answerRecordList = answers.stream().map(vo -> new AnswerRecord(examRecordId, vo.getQuestionId(), vo.getUserAnswer()))
                    .collect(Collectors.toList());

            //1.2 進行AnswerRecord集合的批量保存即可
            //注意:需要自己創建AnswerRecord的業務層,擴展mybatis-plus的功能
            answerRecordService.saveBatch(answerRecordList);
        }
        //3.修改考試紀錄對象(1.狀態改成已完成(進行中 已完成 以批閱)2. endTime時間)
        ExamRecord examRecord = getById(examRecordId);
        examRecord.setEndTime(LocalDateTime.now());
        examRecord.setStatus("已完成");
        updateById(examRecord);
        //調用判斷業務方法完成判卷
        graderExam(examRecordId);
    }

    /**
     * AI智能判卷功能
     *
     * @param examRecordId
     */
    @Override
    public ExamRecord graderExam(Integer examRecordId) throws InterruptedException {

        //1.獲取考生的考試信息(考試紀錄對象 對應的考試試卷(正確答案),答題記錄集合(學生的答案) )
        ExamRecord examRecord = getExamRecodeDetail(examRecordId);
        //2.校驗考試紀錄對應的試卷是否被刪除(正確答案)[已經被刪除,拋出異常即可!試卷狀態改為 以批閱 點評:對應試卷被刪除無法判眷]
        Paper paper = examRecord.getPaper();
        if (paper == null) {
            //已經被刪除了試卷
            examRecord.setStatus("已批閱");
            examRecord.setAnswers("考試對應試卷已經被刪除,無法判卷!");//ai評價
            examRecord.setScore(0);
            updateById(examRecord);
            log.warn("考試沒有正常判定,原因id={}的考試紀錄對應的試卷已經被刪除!!", examRecordId);
            return examRecord;
        }
        //3.校驗考生提交的考試紀錄是否為空:直接零分以批閱
        List<AnswerRecord> answerRecords = examRecord.getAnswerRecords();
        if (ObjectUtils.isEmpty(answerRecords)) {
            //沒有答題
            examRecord.setStatus("已批閱");
            examRecord.setAnswers("學生沒有提交考試紀錄,直接判領!");//ai評價
            examRecord.setScore(0);
            updateById(examRecord);
            log.warn("id={}考試因為學生沒有提交考試紀錄,直接判零分", examRecordId);
            return examRecord;
        }
        //4.聲明兩格變量 紀錄正確的題目數量 以及總分數
        int correctCount = 0;
        int totalScore = 0;
        //5.將試卷中question題目集合 轉乘map(questionId,question) 為了方便根據答題記錄中questionId快速獲取題目對象
        Map<Long, Question> questionMap = paper.getQuestions().stream().collect(Collectors.toMap(Question::getId, q -> q));
        //6.循環學生的答題記錄,在內部進行逐一判題,同時進行正確數量和題目分數的累加
        //建議:容錯處理 單個題拼錯了,這個題0分,不耽誤其他題判斷
        for (AnswerRecord answerRecord : answerRecords) {
            //6.1獲取答題記錄對應的正確題目
            Question question = questionMap.get(answerRecord.getQuestionId().longValue());
            //答題記錄對應題目被刪除了,判斷下一個題
            if (question == null) continue;
            //6.2 獲取正確答案和學生的答案
            String systemanswer = question.getAnswer().getAnswer();
            String userAnswer = answerRecord.getUserAnswer();
            //如果判斷題,用戶提交的答案 T F->TRUE和FALSE
            if ("JUDGE".equals(question.getType())) {
                userAnswer = judgeToTrueOrFalse(userAnswer);
            }
            try {

                if (!"TEXT".equals(question.getType())) {
                    //1.非簡答題
                    //判斷題: 用戶答案TRUE FALSE 正確答案:TRUE FALSE
                    //選擇題:
                    if (userAnswer.equalsIgnoreCase(systemanswer)) {
                        //正確了
                        answerRecord.setIsCorrect(1);
                        answerRecord.setScore(question.getPaperScore().intValue());//設置真實分數
                    } else {
                        //錯誤了
                        answerRecord.setIsCorrect(0);
                        answerRecord.setScore(0);
                    }
                }  else{
                    String prompt = kimiAiService.buildGradingPrompt(question, userAnswer, question.getPaperScore().intValue());
                    String result = kimiAiService.callKimiAI(prompt);
                    JSONObject jsonObject = JSONObject.parseObject(result);
                    //ai給的分數
                    Integer aiScore = jsonObject.getInteger("score");
                    if(aiScore >=question.getPaperScore().intValue()){
                        //題完全正確
                        answerRecord.setScore(question.getPaperScore().intValue());
                        answerRecord.setIsCorrect(1);//完全正確
                        answerRecord.setAiCorrection(jsonObject.getString("feedback"));
                    }else if (aiScore<=0){
                        //證明完全錯誤
                        answerRecord.setScore(0);
                        answerRecord.setIsCorrect(0);
                        answerRecord.setAiCorrection(jsonObject.getString("reason"));
                    }else {
                        //部分正確
                        answerRecord.setScore(aiScore);
                        answerRecord.setIsCorrect(2);
                        answerRecord.setAiCorrection(jsonObject.getString("reason"));
                    }
                }



            } catch (Exception e) {
                //判斷題目錯了,給0分
                answerRecord.setIsCorrect(0);
                answerRecord.setScore(0);
                answerRecord.setAiCorrection("判斷過程中抱錯了,直接0分");
            }
            //進行題目數量的累加和得分累加
            totalScore += answerRecord.getScore();
            if(answerRecord.getIsCorrect() == 1){
                correctCount++;
            }
        }
        //7.修改每一條學生答題記錄(分數,是否正確,簡答題的ai評價)
        answerRecordService.updateBatchById(answerRecords);//答題記錄的批量更新
        //8.調用kimi的模型,生成對應的ai調用設置給考試紀錄對象
        String summaryPrompt = kimiAiService.buildSummaryPrompt(totalScore, paper.getTotalScore().intValue(), paper.getQuestionCount(), correctCount);
        String summary = kimiAiService.callKimiAI(summaryPrompt);
        //9.更新考試紀錄對象即可
        examRecord.setScore(totalScore);
        examRecord.setAnswers(summary);
        examRecord.setStatus("已批閱");
        updateById(examRecord);
        //10.返回考試紀錄對象即可
        log.info("回傳前 answerRecords 內容: {}", examRecord.getAnswerRecords());
        return examRecord;

    }

    //轉化判斷題答案-> TRUE和FALSE
    private String judgeToTrueOrFalse(String userAnswer) {
        userAnswer = userAnswer.toUpperCase();
        switch (userAnswer) {
            case "T":
            case "正確":
            case "對":
            case "TRUE":
                return "TRUE";
            case "F":
            case "錯誤":
            case "不對":
            case "FALSE":
                return "FALSE";
            default:
                return userAnswer;
        }
    }
}
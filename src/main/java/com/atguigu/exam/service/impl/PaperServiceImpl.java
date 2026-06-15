package com.atguigu.exam.service.impl;


import com.atguigu.exam.entity.ExamRecord;
import com.atguigu.exam.entity.Paper;
import com.atguigu.exam.entity.PaperQuestion;
import com.atguigu.exam.entity.Question;
import com.atguigu.exam.mapper.ExamRecordMapper;
import com.atguigu.exam.mapper.PaperMapper;
import com.atguigu.exam.mapper.QuestionMapper;
import com.atguigu.exam.service.ExamService;
import com.atguigu.exam.service.PaperQuestionService;
import com.atguigu.exam.service.PaperService;
import com.atguigu.exam.vo.AiPaperVo;
import com.atguigu.exam.vo.PaperVo;
import com.atguigu.exam.vo.RuleVo;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;


/**
 * 试卷服务实现类
 */
@Slf4j
@Service
public class PaperServiceImpl extends ServiceImpl<PaperMapper, Paper> implements PaperService {


    @Autowired
    private PaperQuestionService paperQuestionService;

    @Autowired
    private QuestionMapper questionMapper;

    @Autowired
    private ExamRecordMapper examRecordMapper;

    /**
     * 手動組成試卷
     *
     * @param paperVo
     */
    @Transactional
    @Override
    public Paper createPaper(PaperVo paperVo) {
        boolean questionIsEmpty = false;//默認沒有題目
        //1.先完善試卷基本信息(默認狀態,總分數,總題目數量)
        Paper paper = new Paper();
        BeanUtils.copyProperties(paperVo, paper);//name description duration
        paper.setStatus("DRAFT");
        if (ObjectUtils.isEmpty(paperVo.getQuestions())) {
            questionIsEmpty = true;
            paper.setTotalScore(BigDecimal.ZERO);
            paper.setQuestionCount(0);
            //保存題目信息 mybatis plus 方法會自動主鍵回顯
            save(paper);
            log.warn("當前試卷:{}沒有組裝題目:只能用於試卷編輯,不能用於考試!!", paper);
            return paper;
        }
        //有題目,根據題目計算數量和總分數
        paper.setQuestionCount(paperVo.getQuestions().size());
        //總分數map->value->value進行累加(BigDecimal.add(xxx))
        Optional<BigDecimal> totalScore = paperVo.getQuestions().values().stream().reduce(BigDecimal::add);
        paper.setTotalScore(totalScore.get());
        //2.保存試卷信息對象(試卷的主鍵)
        save(paper);
        log.debug("當前試卷勾選呢題目信息,正常進行計算和保存!試卷對象信息為:{}", paper);

        //3.判斷試卷是否攜帶了題目集合,攜帶了,進行後續試卷題目中間表處理
        //4. 題目集合的MAP->試卷題目中間表對象集合
        List<PaperQuestion> paperQuestionList = paperVo.getQuestions().entrySet().stream().map(entry -> new PaperQuestion(paper.getId().intValue(), Long.valueOf(entry.getKey()), entry.getValue())).collect(Collectors.toList());
        //5.試卷題目中間表的業務批量插入方法完成批量插入即可
        paperQuestionService.saveBatch(paperQuestionList);
        //6.返回試卷對象信息
        return paper;
    }

    /**
     * 智能組卷
     *
     * @param aiPaperVo
     */
    @Override
    public Paper aiCreatePapea(AiPaperVo aiPaperVo) {
        //1.先完成試卷的基礎信息保存,獲取試卷回顯的id
        Paper paper = new Paper();
        BeanUtils.copyProperties(aiPaperVo, paper);
        paper.setStatus("DRAFT");
        save(paper); //paper就保存了 有主鍵值了
        //2.循環每個規則,在規則下隨機獲取符合條件數量題目
        // 總題目數量
        int questionCount = 0;
        // 總分數
        BigDecimal totalScore = BigDecimal.ZERO;
        for (RuleVo rule : aiPaperVo.getRules()) {
            //校驗,規則需要的題目數量是不是0,是0直接跳出本次循環
            if (rule.getCount() == 0) {
                log.debug("下:{}類別規則下,要求題目數量為0,直接跳出,不選題!", rule.getType().name());
                continue;
            }

            //3.將隨機獲取的題目集合轉成PaperQuestion對象.進行當前規則下的批量保存
            //查詢符合條件的所有題目信息 條件: type =type and category_id in categoryIds
            LambdaQueryWrapper<Question> queryWrapper = new LambdaQueryWrapper<>();
            queryWrapper.eq(Question::getType, rule.getType().name());
            //categoryIds可能為空,沒有類別id就選擇所有!
            queryWrapper.in(!ObjectUtils.isEmpty(rule.getCategoryIds()), Question::getCategoryId, rule.getCategoryIds());
            //查詢符合條件的所有題目集合
            List<Question> questionAllList = questionMapper.selectList(queryWrapper);
            //校驗 可能滿足規則的題目集合為null,直接跳出本次循環
            if (ObjectUtils.isEmpty(questionAllList)) {
                log.debug("下:{}類別規則下,沒有滿足條件的題目,直接跳出,不選題!", rule.getType().name());
                continue;
            }
            //校驗 滿足規則題目的數量和規則的題目數量要對比 ,誰小要誰
            int realNumber = Math.min(rule.getCount(), questionAllList.size());
            totalScore = totalScore.add(BigDecimal.valueOf(realNumber * rule.getScore()));
            //4.在循環規則中,要計算當前規則真實題目數量和分數,並進行累加統計
            questionCount += realNumber;

            //隨機選出符合條件的題目集合
            //打亂原有題目集合(洗牌)
            Collections.shuffle(questionAllList);
            //本次選出來的題目的集合
            List<Question> questionList = questionAllList.subList(0, realNumber);
            //題目集合 轉成 PaperQuestion對象集合
            List<PaperQuestion> paperQuestionList = questionList.stream().map(q -> new PaperQuestion(paper.getId().intValue(), q.getId(), BigDecimal.valueOf(rule.getScore()))).collect(Collectors.toList());
            //進行批量的數據保存
            paperQuestionService.saveBatch(paperQuestionList);
        }
        //5規則都隨機完畢以後,我們進行試卷分數和題目數量的修改
        paper.setTotalScore(totalScore);
        paper.setQuestionCount(questionCount);
        //6.修改試卷對象即可
        updateById(paper);

        //7.返回試卷結構即可
        return paper;
    }

    /**
     * 更新試卷信息
     *
     * @param id
     * @param paperVo
     */
    @Override
    public Paper updatepaper(Integer id, PaperVo paperVo) {
        Paper paper = getById(id);
        //校驗:
        //1.發布狀態的試卷不應該更新
        if ("PUBLISHED".equals(paper.getStatus())) {
            throw new RuntimeException("當前試卷:%s 處於發布狀態,無法更新!".formatted(id));
        }
        //2.更新後的試卷名子不要重複
        LambdaQueryWrapper<Paper> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.ne(Paper::getId, id);
        queryWrapper.eq(Paper::getName, paperVo.getName());
        long count = count(queryWrapper);
        if (count > 0) {
            throw new RuntimeException("更新後的試卷名稱:%s與其他的試卷名稱相同,更新失敗".formatted(paperVo.getName()));
        }

        BeanUtils.copyProperties(paperVo, paper);
        //總題目數量
        paper.setQuestionCount(paperVo.getQuestions().size());
        //總分數
        Optional<BigDecimal> totalScore = paperVo.getQuestions().values().stream().reduce(BigDecimal::add);
        paper.setTotalScore(totalScore.get());
        //試卷一對一的關係,我們可以直接更新即可
        updateById(paper);

        //更新涉及試卷表和試卷題目中間表
        //試卷題目中間表對多的關係: 先刪除原有題目,再插入新的題目即可
        //先刪除
        LambdaQueryWrapper<PaperQuestion> paperQuestionLambdaQueryWrapper = new LambdaQueryWrapper<>();
        paperQuestionLambdaQueryWrapper.eq(PaperQuestion::getPaperId, id);
        paperQuestionService.remove(paperQuestionLambdaQueryWrapper);
        //在插入
        List<PaperQuestion> paperQuestionList = paperVo.getQuestions().entrySet().stream().map(
                entry -> new PaperQuestion(paper.getId().intValue(), Long.valueOf(entry.getKey()), entry.getValue())).collect(Collectors.toList());
        //5.試卷題目中間表的業務批量插入方法完成批量插入即可
        paperQuestionService.saveBatch(paperQuestionList);
        return paper;

    }

    /**
     * 刪除試卷的業務
     *
     * @param id
     */
    @Override
    public void removePaper(Integer id) {
        //前置數據校驗
        Paper paper = getById(id);
        if ("PUBLISHED".equals(paper.getStatus())) {
            throw new RuntimeException("id=%s 試卷處於發布狀態,不能直接刪除,可以先修改為草稿狀態!".formatted(id));
        }
        //檢查考試中是否有引用我們的試卷,有,我們也不能刪除
        LambdaQueryWrapper<ExamRecord> examRecordLambdaQueryWrapper = new LambdaQueryWrapper<>();
        examRecordLambdaQueryWrapper.eq(ExamRecord::getExamId, id);
        Long count = examRecordMapper.selectCount(examRecordLambdaQueryWrapper);
        if(count >0){
            throw new RuntimeException("當前id:%s的試卷關聯了%s條考試紀錄,無法刪除".formatted(id,count));
        }
        //刪除自身
        removeById(id);
        //刪除試卷和題目的中間表
        LambdaQueryWrapper<PaperQuestion> paperQuestionLambdaQueryWrapper = new LambdaQueryWrapper<>();
        paperQuestionLambdaQueryWrapper.eq(PaperQuestion::getPaperId, id);
        paperQuestionService.remove(paperQuestionLambdaQueryWrapper);

    }

    /**
     * 查詢試卷詳情接口
     *
     * @param id
     */
    @Override
    public Paper getPaperById(Integer id) {
        //1.查詢試卷對象,根據id
        Paper paper = getById(id);
        //2.在questionMapper定義一個多表查詢方法,根據試卷id->對應的題目集合
        List<Question> questionList = questionMapper.selectQuestionByPaperId(id);

        //校驗: 試卷對應的題目是否為空
        if(ObjectUtils.isEmpty(questionList)){
            log.warn("試卷中沒有題目,試卷不能用於考試!可以用於後續修改");
            return paper;
        }
        //3.對題目集合進行排序處理(選擇題->判斷題->)
        //根據question Type類型排序! CHOICE->0 JUDGE->1 TEXT ->2
        questionList.sort((q1,q2)->Integer.compare(typeToInt(q1.getType()), typeToInt(q2.getType())));
        //4.題目集合賦予試卷對象
        paper.setQuestions(questionList);
        //5.返回完整試卷對象即可
        return paper;
    }

    private int typeToInt(String type) {
        switch (type) {
            case "CHOICE":return 1;
            case "JUDGE":return 2;
            case "TEXT":return 3;
            default: return 4;
        }
    }
}
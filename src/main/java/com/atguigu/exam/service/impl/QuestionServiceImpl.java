package com.atguigu.exam.service.impl;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.atguigu.exam.common.CacheConstants;
import com.atguigu.exam.entity.PaperQuestion;
import com.atguigu.exam.entity.Question;
import com.atguigu.exam.entity.QuestionAnswer;
import com.atguigu.exam.entity.QuestionChoice;
import com.atguigu.exam.mapper.PaperQuestionMapper;
import com.atguigu.exam.mapper.QuestionAnswerMapper;
import com.atguigu.exam.mapper.QuestionChoiceMapper;
import com.atguigu.exam.mapper.QuestionMapper;
import com.atguigu.exam.service.KimiAiService;
import com.atguigu.exam.service.QuestionService;
import com.atguigu.exam.utils.ExcelUtil;
import com.atguigu.exam.utils.RedisUtils;
import com.atguigu.exam.vo.AiGenerateRequestVo;
import com.atguigu.exam.vo.QuestionImportVo;
import com.atguigu.exam.vo.QuestionQueryVo;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.compress.harmony.unpack200.bytecode.NewAttribute;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 题目Service实现类
 * 实现题目相关的业务逻辑
 */
@Slf4j
@Service
public class QuestionServiceImpl extends ServiceImpl<QuestionMapper, Question> implements QuestionService {


    @Autowired
    private QuestionMapper questionMapper;

    @Autowired
    private QuestionAnswerMapper questionAnswerMapper;

    @Autowired
    private QuestionChoiceMapper questionChoiceMapper;

    @Autowired
    private PaperQuestionMapper paperQuestionMapper;

    @Autowired
    private KimiAiService kimiAiService;


    @Autowired
    private RedisUtils redisUtils;

    /**
     * 分頁查詢題目信息:方案2 進行嵌套查詢 分布查詢
     *
     * @param questionPage
     * @param questionQueryVo
     */
    @Override
    public void queryQuestionListByPage(Page<Question> questionPage, QuestionQueryVo questionQueryVo) {
        questionMapper.selectQuestionPage(questionPage, questionQueryVo);

    }

    /**
     * 查詢題目的詳情
     * 方案1: 嵌套結果 連表查詢+result[可以使用,沒有分頁]
     * 方案2: 嵌套查詢 分步查詢 [可以使用,沒有必要 1+n]
     * 方案3 查詢+java代碼賦值
     *
     * @param id
     * @return
     */
    @Override
    public Question queryQuestionById(Long id) {

        //1.查詢題目詳情對象
        Question question = getById(id);
        //2.查詢題目對應的答案
        if (question == null) {

            throw new RuntimeException("查詢id為%s的題目已經不存在!".formatted(id));
        }
        QuestionAnswer questionAnswer = questionAnswerMapper.selectOne(new LambdaQueryWrapper<QuestionAnswer>().eq(QuestionAnswer::getQuestionId, id));
        question.setAnswer(questionAnswer);

        //3.查詢題目對應的選項(只有選擇題才有選項)
        if ("CHOICE".equals(question.getType())) {
            List<QuestionChoice> questionChoices = questionChoiceMapper.selectList(new LambdaQueryWrapper<QuestionChoice>().eq(QuestionChoice::getQuestionId, id));
            //4.題目詳情賦值
            question.setChoices(questionChoices);

        }


        //5. 進行redis的數據緩存zset
        new Thread(() -> {
            incrementQuestionScore(question.getId());
        }).start();
        return question;
    }

    /**
     * 保存題目信息
     *
     * @param question
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public void saveQuestion(Question question) {
        //1.先判斷不能重複,同一個type類型下(選擇題 簡單 判斷題) title不能重複
        LambdaQueryWrapper<Question> queryWrapper = new LambdaQueryWrapper<Question>();
        queryWrapper.eq(Question::getType, question.getType());
        queryWrapper.eq(Question::getTitle, question.getTitle());
        long count = count(queryWrapper);
        if (count > 0) {
            throw new RuntimeException("在%S類型,已經存在名為%s的題目信息,保存失敗".formatted(question.getType(), question.getTitle()));

        }
        //2.保存題目信息(先保存題目,保存了題目你才有題目的id 才可以進行的後續的答案和選項的保存)
        save(question);//mybatis-plus提供的方法,自動主鍵回顯
        //3.判斷是不是選擇題,是,根據選項的正確給答案賦值 同時將選項插入選項表
        QuestionAnswer answer = question.getAnswer(); //獲取答案對象 如果是選擇題 答案屬性為""
        answer.setQuestionId(question.getId());
        if ("CHOICE".equals(question.getType())) {
            List<QuestionChoice> questionChoices = question.getChoices();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < questionChoices.size(); i++) {
                QuestionChoice choice = questionChoices.get(i);
                choice.setSort(i);
                choice.setQuestionId(question.getId());
                //保存選項[循環+數據庫保存]
                questionChoiceMapper.insert(choice);
                //A,D
                if (choice.getIsCorrect()) {
                    if (sb.length() > 0) {
                        sb.append(",");
                    }
                    sb.append((char) ('A' + i));

                }
            }
            answer.setAnswer(sb.toString());
        }
        //4.完成答案數據的插入
        questionAnswerMapper.insert(answer);
    }

    /**
     * 更新題目信息
     *
     * @param question
     */
    @Override
    public void updateQuestion(Question question) {
        //1.進行判斷 不同的題目id的title不能相同
        LambdaQueryWrapper<Question> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(Question::getTitle, question.getTitle());
        //把自己排除掉 不然sql執行時會找到自己 count會永遠大於1
        queryWrapper.ne(Question::getId, question.getId());
        long count = count(queryWrapper);
        if (count > 0) {
            throw new RuntimeException("修改題目的新的title: %s 已經被其他題目使用了!更新失敗".formatted(question.getTitle()));
        }
        //2.進行題目信息的更新
        updateById(question);
        //3.獲取答案對象
        QuestionAnswer answer = question.getAnswer();
        //4.判斷是選擇題[1.刪除原有選項,2.插加新的選項3.拼接正確的答案 4.給答案對象答案賦值]
        if ("CHOICE".equals(question.getType())) {
            //拿傳進來的選項
            List<QuestionChoice> questionChoices = question.getChoices();
            //刪除原有選項--根據傳進來的id
            questionChoiceMapper.delete(new LambdaQueryWrapper<QuestionChoice>().eq(QuestionChoice::getQuestionId, question.getId()));
            //接受新的答案
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < questionChoices.size(); i++) {
                QuestionChoice choice = questionChoices.get(i);
                choice.setId(null);
                choice.setCreateTime(null);
                choice.setUpdateTime(null);
                choice.setSort(i);
                choice.setQuestionId(question.getId());
                questionChoiceMapper.insert(choice);
                if (choice.getIsCorrect()) {
                    if (sb.length() > 0) {
                        sb.append(",");
                    }
                    sb.append((char) ('A' + i));
                }
            }
            answer.setAnswer(sb.toString());
        }
        //5.進行答案對的更新


        questionAnswerMapper.updateById(answer);

    }

    /**
     * 刪除題目信息
     *
     * @param id
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public void removeQuestionById(Long id) {
        //1.檢查是否有關聯的試卷題目,有刪除失敗
        LambdaQueryWrapper<PaperQuestion> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(PaperQuestion::getQuestionId, id);
        Long count = paperQuestionMapper.selectCount(queryWrapper);
        if (count > 0) {
            throw new RuntimeException("id為:%s的題目正在被試卷正在引用: ,引用次數為:%s,刪除失敗 ".formatted(id, count));
        }
        //2.刪除題目本身
        removeById(id);
        //3.刪除關聯的子數據:選項和答案
        questionChoiceMapper.delete(new LambdaQueryWrapper<QuestionChoice>().eq(QuestionChoice::getQuestionId, id));
        questionAnswerMapper.delete(new LambdaQueryWrapper<QuestionAnswer>().eq(QuestionAnswer::getQuestionId, id));
        //4.添加事務註解


    }

    /**
     * 查詢熱門題目
     *
     * @param size
     */
    @Override
    public List<Question> queryPopularList(Integer size) {
        List<Question> popularQuestion = new ArrayList<>();
        Set<Object> popularIds = redisUtils.zReverseRange(CacheConstants.POPULAR_QUESTIONS_KEY, 0, size - 1);

        if (!ObjectUtils.isEmpty(popularIds)) {
            List<Long> longList = popularIds.stream()
                    .map(id -> Long.valueOf(id.toString()))
                    .collect(Collectors.toList());

            for (Long id : longList) {
                // 直接複用已有的 queryQuestionById，它已經幫你填充了選項和答案
                try {
                    Question question = queryQuestionById(id);
                    if (question != null) {
                        popularQuestion.add(question);
                    }
                } catch (RuntimeException e) {
                    // 題目已被刪除，跳過即可
                    log.warn("熱榜題目 id:{} 已不存在，跳過", id);
                }
            }

            int diff = size - popularQuestion.size();
            if (diff > 0) {
                LambdaQueryWrapper<Question> queryWrapper = new LambdaQueryWrapper<>();
                queryWrapper.orderByDesc(Question::getCreateTime);
                List<Long> exisQuestionId = popularQuestion.stream()
                        .map(Question::getId)
                        .collect(Collectors.toList());
                queryWrapper.notIn(!ObjectUtils.isEmpty(exisQuestionId), Question::getId, exisQuestionId);
                queryWrapper.last("limit " + diff);
                List<Question> newQuestions = list(queryWrapper);

                // 補充的題目也要填充選項和答案
                for (Question q : newQuestions) {
                    try {
                        popularQuestion.add(queryQuestionById(q.getId()));
                    } catch (RuntimeException e) {
                        log.warn("補充題目 id:{} 已不存在，跳過", q.getId());
                    }
                }
            }
        }

        return popularQuestion; // ← 別忘了 return！
    }

    /**
     * 根據文件生成預覽數據集合
     *
     * @param file
     */
    @Override
    public List<QuestionImportVo> previewExcel(MultipartFile file) throws IOException {
        //1.文件校驗(非空|格式問題xls xlsx格式結尾)
        if (file.isEmpty()) {
            throw new RuntimeException("生成預覽數據的表格文件為空!");
        }
        String filename = file.getOriginalFilename();
        if (!filename.endsWith("xls") && !filename.endsWith("xlsx")) {
            throw new RuntimeException("上船的文件格是錯誤,必須是xls或者xlsx格式");

        }
        //2.ExcelUtils工具解析file輸入流-> List<QuestionImportVo>
        List<QuestionImportVo> questionImportVoList = ExcelUtil.parseExcel(file);
        //3.返回結果
        return questionImportVoList;
    }

    /**
     * 批量導入的題目信息
     *
     * @param questions
     */
    @Override
    public String importQuestions(List<QuestionImportVo> questions) {
        //1.傳入預覽數據集合非空判斷
        if (ObjectUtils.isEmpty(questions)) {
            return "批量導入結束,本次沒有題目導入! 傳遞的數據為空!";
        }
        //2.定義服務降級的代碼結構
        int successNumber = 0; //導入成功的數量


        for (QuestionImportVo questionImportVo : questions) {
            try {
                //3. 循環中,進行vo ->question 以及題目保存業務的調用
                Question question = new Question();
                //目標和源的屬性名相同
                //可以批量的給相同屬性賦值(questionImportVo的屬性賦值給question)
                //1.參數1 源對象 參數2:目標對象 要求:屬性名相同的賦值
                //1. questionImportVo -> question -> 屬性-> question對象 (轉換與賦值)
                BeanUtils.copyProperties(questionImportVo, question);

                //2  questionImportVo -> List<ChoiceImportDto> choices -> question對象-> List<QuestionChoice> choices;(選擇題才要)
                if ("CHOICE".equals(question.getType())) {
                    List<QuestionChoice> questionChoices = new ArrayList<>(questionImportVo.getChoices().size());
                    for (QuestionImportVo.ChoiceImportDto importVoChoice : questionImportVo.getChoices()) {
                        QuestionChoice questionChoice = new QuestionChoice();
                        questionChoice.setContent(importVoChoice.getContent());
                        questionChoice.setIsCorrect(importVoChoice.getIsCorrect());
                        questionChoice.setSort(importVoChoice.getSort());
                        questionChoices.add(questionChoice);

                    }
                    //選項賦值給question對象
                    question.setChoices(questionChoices);
                }
                //3. questionImportVo -> anser和 keyword -> Answer對象-> question對象 -> answer
                QuestionAnswer questionAnswer = new QuestionAnswer();
                questionAnswer.setAnswer(questionImportVo.getAnswer());
                questionAnswer.setKeywords(questionImportVo.getKeywords());
                question.setAnswer(questionAnswer);

                saveQuestion(question);

                successNumber++;


            } catch (Exception e) {
                log.error("保存{}題目失敗了", questionImportVo.getTitle());
            }
        }
        //3.循環中,進行vo->question 以及進行題目保存業務的調用

        //4.拼接我們反饋的結構: 題目批量導入接口調用結束, 共計導入x條 數據一共x條
        String result = "題目批量導入接口調用結束,共導入%s條,數據共%s條!!".formatted(successNumber, questions.size());
        return result;
    }

    /**
     * ai批量題目生成
     *
     * @param request 生成題目的參數
     * @return 返回的預覽數據
     */
    @Override
    public List<QuestionImportVo> aiGenerateQuestion(AiGenerateRequestVo request) throws InterruptedException {
        //1.生成對應的提示詞
        String prompt = kimiAiService.buildPrompt(request);
        log.debug("ai出題的條件為:{},生成對應的提示詞為:{}", request, prompt);
        //2.調用ai模型獲取結果
        String response = kimiAiService.callKimiAI(prompt);
        //3.進行結果的解析即可
        //3.1判定開始(```json)和結束字符的位置(```)
        int startIndex = response.indexOf("```json");
        int endIndex = response.lastIndexOf("```");
        if (startIndex != -1 && endIndex != -1 && startIndex < endIndex) {
            //數據結構是正確的
            String resultJson = response.substring(startIndex + 7, endIndex);
            //fastjson
            JSONObject jsonObject = JSONObject.parseObject(resultJson);
            JSONArray questions = jsonObject.getJSONArray("questions");
            List<QuestionImportVo> questionImportVoList = new ArrayList<>();
            for (int i = 0; i < questions.size(); i++) {
                //循環解析內容{}=>QuestionImportVo
                JSONObject itemObject = questions.getJSONObject(i);
                QuestionImportVo questionImportVo = new QuestionImportVo();
                questionImportVo.setTitle(itemObject.getString("title"));
                questionImportVo.setType(itemObject.getString("type"));
                questionImportVo.setMulti(itemObject.getBoolean("multi"));
                questionImportVo.setCategoryId(request.getCategoryId());
                questionImportVo.setDifficulty(itemObject.getString("difficulty"));
                questionImportVo.setScore(itemObject.getInteger(("score")));
                questionImportVo.setAnalysis(itemObject.getString("analysis"));
                questionImportVo.setAnswer(itemObject.getString("answer"));
                //選擇題選項
                if("CHOICE".equals(questionImportVo.getType())) {
                    //獲取選項的json數組
                    JSONArray choices = itemObject.getJSONArray("choices");
                    List<QuestionImportVo.ChoiceImportDto> choiceImportDtoList = new ArrayList<>();
                    for (int j = 0; j < choices.size(); j++) {
                        QuestionImportVo.ChoiceImportDto choiceImportDto = new QuestionImportVo.ChoiceImportDto();
                        choiceImportDto.setContent(choices.getJSONObject(j).getString("content"));
                        choiceImportDto.setIsCorrect(choices.getJSONObject(j).getBoolean("isCorrect"));
                        choiceImportDto.setSort(choices.getJSONObject(j).getInteger("sort"));
                        choiceImportDtoList.add(choiceImportDto);

                    }
                    questionImportVo.setChoices(choiceImportDtoList);


                }
                questionImportVoList.add(questionImportVo);


            }
            return questionImportVoList;
        }
        throw new RuntimeException("ai生成題目的結果結構錯誤,無法進行解析!具體的數據為:%s".formatted(response));
    }


    /**
     * 方法進行題目加分,在排行榜中,被異步調用
     *
     * @param questionId
     */
    private void incrementQuestionScore(Long questionId) {
        Double score = redisUtils.zIncrementScore(CacheConstants.POPULAR_QUESTIONS_KEY, questionId, 1);
        log.debug("完成id:{}題目的熱榜分數累計,累計後的分數為:{}", questionId, score);
    }
}
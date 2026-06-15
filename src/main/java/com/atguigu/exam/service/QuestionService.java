package com.atguigu.exam.service;

import com.atguigu.exam.entity.Question;
import com.atguigu.exam.vo.AiGenerateRequestVo;
import com.atguigu.exam.vo.QuestionImportVo;
import com.atguigu.exam.vo.QuestionQueryVo;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/**
 * 题目业务服务接口 - 定义题目相关的业务逻辑
 * 
 * Spring Boot三层架构教学要点：
 * 1. Service层：业务逻辑层，位于Controller和Mapper之间
 * 2. 接口设计：定义业务方法规范，便于不同实现类的切换
 * 3. 继承IService：使用MyBatis Plus提供的通用服务接口，减少重复代码
 * 4. 事务管理：Service层是事务的边界，复杂业务操作应该加@Transactional
 * 5. 业务封装：将复杂的数据操作封装成有业务意义的方法
 * 
 * MyBatis Plus教学：
 * - IService<T>：提供基础的CRUD方法（save、update、remove、list等）
 * - 自定义方法：在接口中定义特定业务需求的方法
 * - 实现类：继承ServiceImpl<Mapper, Entity>并实现自定义业务方法
 * 
 * 设计原则：
 * - 单一职责：专门处理题目相关的业务逻辑
 * - 开闭原则：通过接口定义，便于扩展新的实现
 * - 依赖倒置：Controller依赖接口而不是具体实现
 * 
 * @author 智能学习平台开发团队
 * @version 1.0
 */
public interface QuestionService extends IService<Question> {


    /**
     * 分頁查詢題目信息:方案2 進行嵌套查詢 分布查詢
     * @param questionPage
     * @param questionQueryVo
     */
    void queryQuestionListByPage(Page<Question> questionPage, QuestionQueryVo questionQueryVo);

    /**
     * 查詢題目的詳情
     * @param id
     * @return
     */
    Question queryQuestionById(Long id);

    /**
     * 保存題目信息
     * @param question
     */
    void saveQuestion(Question question);

    /**
     * 更新題目信息
     * @param question
     */
    void updateQuestion(Question question);

    /**
     * 刪除題目信息
     * @param id
     *
     */
    void removeQuestionById(Long id);

    /**
     * 查詢熱門題目
     * @param size
     */
    List<Question> queryPopularList(Integer size);

    /**
     * 根據文件生成預覽數據集合
     * @param file
     */
    List<QuestionImportVo> previewExcel(MultipartFile file) throws IOException;

    /**
     * 批量導入的題目信息
     */
    String importQuestions(List<QuestionImportVo> questions);

    /**
     * ai批量題目生成
     * @param request 生成題目的參數
     * @return 返回的預覽數據
     */
    List<QuestionImportVo> aiGenerateQuestion(AiGenerateRequestVo request) throws InterruptedException;
}
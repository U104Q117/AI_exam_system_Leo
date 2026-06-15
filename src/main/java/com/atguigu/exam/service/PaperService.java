package com.atguigu.exam.service;

import com.atguigu.exam.entity.Paper;
import com.atguigu.exam.vo.AiPaperVo;
import com.atguigu.exam.vo.PaperVo;
import com.baomidou.mybatisplus.extension.service.IService;

/**
 * 试卷服务接口
 */
public interface PaperService extends IService<Paper> {

    /**
     * 手動組成試卷
     */
    Paper createPaper(PaperVo paperVo);

    /**
     * 智能組卷
     */
    Paper aiCreatePapea(AiPaperVo aiPaperVo);

    /**
     * 更新試卷信息
     */
    Paper updatepaper(Integer id, PaperVo paperVo);

    /**
     * 刪除試卷的業務
     */
    void removePaper(Integer id);

    /**
     * 查詢試卷詳情接口
     */
    Paper getPaperById(Integer id);

}
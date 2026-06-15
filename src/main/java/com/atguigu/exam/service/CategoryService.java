package com.atguigu.exam.service;

import com.atguigu.exam.entity.Category;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;

public interface CategoryService extends IService<Category> {


    /**
     * 查詢分類列表同時查詢分類的題目數量
     * @return
     */
    List<Category> findCategoryList();

    /**
     * 查詢分類的樹狀列表
     * @return
     */
    List<Category> findCategoryTreeList();

    /**
     * 保存分類信息
     * @param category
     */
    void savaCategory(Category category);

    /**
     * 更新分類信息
     * @param category
     */
    void updateCategory(Category category);

    /**
     * 刪除分類業務
     * @param id
     */
    void removeCategory(Long id);
}
package com.atguigu.exam.service.impl;


import com.atguigu.exam.entity.Category;
import com.atguigu.exam.entity.Question;
import com.atguigu.exam.mapper.CategoryMapper;
import com.atguigu.exam.mapper.QuestionMapper;
import com.atguigu.exam.service.CategoryService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.injector.methods.UpdateById;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.compress.harmony.pack200.NewAttribute;
import org.apache.ibatis.annotations.Update;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;


@Slf4j
@Service
public class CategoryServiceImpl extends ServiceImpl<CategoryMapper, Category> implements CategoryService {


    @Autowired
    private QuestionMapper questionMapper;

    /**
     * 查詢分類列表同時查詢分類的題目數量
     *
     * @return
     */
    @Override
    public List<Category> findCategoryList() {
        //1. 查詢所有分類信息集合(單表操作)-> mybatis-plus提供的list方法
        // 查詢回來的list<category>裡面沒有count字段
        LambdaQueryWrapper<Category> queryWrapper = new LambdaQueryWrapper();
        queryWrapper.orderByAsc(Category::getSort);
        List<Category> categoryList = list(queryWrapper);

        //2. 查詢方法, categroy_id進行分組,並且統計每分類下的count
        //map裡面裝 categoryId,count
        List<Map<String, Long>> mapList = questionMapper.selectCategoryQuestionCount();
        System.out.println(mapList);

        //3.題目查詢的分類的題目數量賦值給分類集合
        //List<Map> 轉Map類型
        Map<Long, Long> countmap = mapList.stream().collect(Collectors.toMap(m -> m.get("category_id"), m -> m.get("count")));
        for (Category category : categoryList) {
            //category設置次數,用查詢的總id數來查題目數量
            category.setCount(countmap.getOrDefault(category.getId(), 0L));
        }
        return categoryList;


    }

    /**
     * 查詢分類的樹狀列表
     *
     * @return
     */
    @Override
    public List<Category> findCategoryTreeList() {
        //1. 查詢所有分類信息集合(單表操作)-> mybatis-plus提供的list方法
        // 查詢回來的list<category>裡面沒有count字段
        LambdaQueryWrapper<Category> queryWrapper = new LambdaQueryWrapper();
        queryWrapper.orderByAsc(Category::getSort);
        List<Category> categoryList = list(queryWrapper);

        //2. 查詢方法, categroy_id進行分組,並且統計每分類下的count
        //map裡面裝 categoryId,count
        List<Map<String, Long>> mapList = questionMapper.selectCategoryQuestionCount();
        System.out.println(mapList);

        //3.題目查詢的分類的題目數量賦值給分類集合
        //List<Map> 轉Map類型
        Map<Long, Long> countmap = mapList.stream().collect(Collectors.toMap(m -> m.get("category_id"), m -> m.get("count")));
        for (Category category : categoryList) {
            //category設置次數,用查詢的總id數來查題目數量
            category.setCount(countmap.getOrDefault(category.getId(), 0L));
        }
        //4.分類信息進行分組使用(parent_id)分組  --->此為子分類
        //key parent
        //value -list <子分類>

        Map<Long, List<Category>> longListMap = categoryList.stream().collect(Collectors.groupingBy(Category::getParentId));

        //5.篩選分類信息 父分類parentid ==0 用它來篩選分組 --->此為父分類
        List<Category> parentCategoryList = categoryList.stream().filter(c -> c.getParentId() == 0).collect(Collectors.toList());

        //6. 給一級分類循環,獲取子分類,計算count(父分類的count+所有子分類的count)
        for (Category parentCategory : parentCategoryList) {
            //子分類獲得id
            List<Category> sonCategoryList = longListMap.getOrDefault(parentCategory.getId(), new ArrayList<>());
            //父分類裝子分類
            parentCategory.setChildren(sonCategoryList);
            //計算子分類的次數求和
            Long sonCount = sonCategoryList.stream().collect(Collectors.summingLong(Category::getCount));
            //父分類原本次數+子分類原本次數 裝回去parentCategorylist
            parentCategory.setCount(parentCategory.getCount() + sonCount);
        }

        return parentCategoryList;

    }

    /**
     * 保存分類信息
     *
     * @param category
     */
    @Override
    public void savaCategory(Category category) {
        //1.當前父分類下不能存在同名的子分類
        LambdaQueryWrapper<Category> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(Category::getParentId, category.getParentId());
        queryWrapper.eq(Category::getName, category.getName());
        Long count = count(queryWrapper);
        if (count > 0) {
            throw new RuntimeException("%s父分類下,已經存在名為:%s的子分類信息!本次添加失敗!".formatted(category.getParentId(), category.getName()));
        }
        //2.保存當前分類
        save(category);
    }

    /**
     * 更新分類信息
     *
     * @param category
     */
    @Override
    public void updateCategory(Category category) {
        //1.校驗 同一個父類下,不能與其他的子分類的name相同,可以和自己的原來name相同
        LambdaQueryWrapper<Category> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(Category::getParentId, category.getParentId());
        queryWrapper.eq(Category::getName, category.getName());
        queryWrapper.ne(Category::getId, category.getId());
        long count = count(queryWrapper);
        if (count > 0) {
            throw new RuntimeException("%s父分類下,已經存在名為:%s的子分類信息!本次更新失敗!".formatted(category.getParentId(), category.getName()));
        }
        //2.更新分類信息
        updateById(category);
    }

    /**
     * 刪除分類業務
     *
     * @param id
     */
    @Override
    public void removeCategory(Long id) {
        //1.判斷是否為一級分類
        Category category = getById(id);
        if (category == null) {
            log.debug("再刪除前已經被刪除了");
            return;
        }
        if (category.getParentId() == 0) {
            //一級分類 不能刪
            throw new RuntimeException("id = %s的分類為一級分類,不能被刪除".formatted(id));
        }

        //2.判定有沒有關聯的題目
        LambdaQueryWrapper<Question> questionLambdaQueryWrapper = new LambdaQueryWrapper<>();
        questionLambdaQueryWrapper.eq(Question::getCategoryId, id);
        Long count = questionMapper.selectCount(questionLambdaQueryWrapper);
        if (count > 0) {
            throw new RuntimeException("id = %s的分類刪除失敗!因為下面有關連的題目,關聯的數量:{}".formatted(id,count));
        }
        //3.才可以進行刪除分類
        removeById(id);
    }
}
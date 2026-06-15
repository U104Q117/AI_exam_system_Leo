package com.atguigu.exam.exceptionhandlers;

import com.atguigu.exam.common.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局異常處理類
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    //定義異常處理的handler
    @ExceptionHandler(Exception.class)
    public Result exceptionHandler(Exception e){
        //打印日志
        e.printStackTrace(); //錯誤的堆棧信息先打印
        log.error("代碼出現異常,異常信息為:{}",e.getMessage());
        return Result.error(e.getMessage());
    }
}

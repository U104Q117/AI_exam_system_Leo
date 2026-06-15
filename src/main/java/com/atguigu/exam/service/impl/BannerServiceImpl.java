package com.atguigu.exam.service.impl;

import com.atguigu.exam.entity.Banner;
import com.atguigu.exam.mapper.BannerMapper;
import com.atguigu.exam.service.BannerService;

import com.atguigu.exam.service.FileUploadService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import io.minio.errors.*;
import lombok.AllArgsConstructor;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 轮播图服务实现类
 */
@Service
public class BannerServiceImpl extends ServiceImpl<BannerMapper, Banner> implements BannerService {

    @Autowired
    private FileUploadService fileUploadService;
    @Override
    public String uploadBannerImage(MultipartFile file) throws ServerException, InsufficientDataException, ErrorResponseException, IOException, NoSuchAlgorithmException, InvalidKeyException, InvalidResponseException, XmlParserException, InternalException {
        //文件非空校驗
        if(file.isEmpty()){
            throw new RuntimeException("上傳的輪播圖文件為空!上傳失敗");
        }

        //文件的類型 image
        String contentType = file.getContentType();
        if(ObjectUtils.isEmpty(contentType)|| !contentType.startsWith("image" )){
            throw new RuntimeException("上傳的輪播圖文件類型錯誤!上傳失敗");
        }

        //調用文件上傳業務
        String imageUrl = fileUploadService.uploadFile("banners", file);


        //回顯地址
        return imageUrl;

    }
}
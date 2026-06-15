package com.atguigu.exam.service.impl;

import com.atguigu.exam.config.properties.MinioProperties;
import com.atguigu.exam.service.FileUploadService;
import io.minio.*;
import io.minio.errors.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.UUID;

/**
 * projectName: com.atguigu.exam.service.impl
 *
 * @author: 赵伟风
 * description:
 */
@Service
@Slf4j
public class FileUploadServiceImpl implements FileUploadService {

    @Autowired
    private MinioClient minioClient;

    @Autowired
    private MinioProperties minioProperties;

    @Override
    public String uploadFile(String folder, MultipartFile file) throws ServerException, InsufficientDataException, ErrorResponseException, IOException, NoSuchAlgorithmException, InvalidKeyException, InvalidResponseException, XmlParserException, InternalException {
        //1. 連接minio的客戶端
        //2. 判斷桶是否存在
        boolean bucketExists = minioClient.bucketExists(BucketExistsArgs.builder().bucket(minioProperties.getBucketName()).build());
        //3. 不存在創建桶,並且設置訪問權限
        if (!bucketExists) {
            String policy = """
                    {
                      "Statement" : [ {
                        "Action" : "s3:GetObject",
                        "Effect" : "Allow",
                        "Principal" : "*",
                        "Resource" : "arn:aws:s3:::%s/*"
                      } ],
                      "Version" : "2012-10-17"
                    }""".formatted(minioProperties.getBucketName());
            minioClient.makeBucket(MakeBucketArgs.builder().bucket(minioProperties.getBucketName()).build());
            minioClient.setBucketPolicy(SetBucketPolicyArgs.builder().bucket(minioProperties.getBucketName()).config(policy).build());

        }
        //4. 上傳文件
        // 希望在minio的服務器中,創建一個文件夾,存對象
        // banners/guigu.png -> minio banners -> guigu.png

        String objectName = folder+"/"+new SimpleDateFormat("yyyyMMdd").format(new Date()) +"/"+ UUID.randomUUID().toString().replaceAll("-","")+file.getOriginalFilename();

        minioClient.putObject(PutObjectArgs.builder()
                        .bucket(minioProperties.getBucketName())
                        .contentType(file.getContentType())
                        .object(objectName)
                         // stream上傳文件的輸入流的數據
                         //參數1 :就是要上傳文件的輸入流
                         //參數2 :上傳文件的字節大小
                        .stream(file.getInputStream(),file.getSize(),-1)
                .build());
        //5. 拼接回顯地址
        // url =端點+/+桶+/+對象名
        String url =String.join("/",minioProperties.getEndpoint(),minioProperties.getBucketName(),objectName);
        log.info("文件上傳成功,回顯地址為:{}",url);


        return url;
    }
}

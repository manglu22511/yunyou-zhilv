package com.cykj.util;

import com.cykj.config.MinioConfig;
import com.cykj.exception.BusinessException;
import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Minio 文件上传工具：头像等文件存储后返回可访问的 URL
 */
@Slf4j
@Component
public class MinioUtils {

    @Autowired
    private MinioClient minioClient;

    @Autowired
    private MinioConfig minioConfig;

    /**
     * 上传文件到 Minio，返回可访问的 URL
     *
     * @param file 前端上传的文件
     * @param dir  存储目录（如 avatar）
     * @return 文件访问 URL
     */
    public String upload(MultipartFile file, String dir) {
        try {
            String bucketName = minioConfig.getBucketName();
            // 桶不存在则创建
            boolean exists = minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucketName).build());
            if (!exists) {
                minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucketName).build());
            }

            String originalName = file.getOriginalFilename();
            String suffix = "";
            if (originalName != null && originalName.contains(".")) {
                suffix = originalName.substring(originalName.lastIndexOf("."));
            }
            // 按日期分目录，避免单目录文件过多
            String datePath = LocalDate.now().toString();
            String objectName = dir + "/" + datePath + "/" + UUID.randomUUID().toString().replace("-", "") + suffix;

            try (InputStream is = file.getInputStream()) {
                minioClient.putObject(PutObjectArgs.builder()
                        .bucket(bucketName)
                        .object(objectName)
                        .stream(is, file.getSize(), -1)
                        .contentType(file.getContentType())
                        .build());
            }

            // 拼接可访问 URL：{url}/{bucket}/{object}
            return minioConfig.getUrl() + "/" + bucketName + "/" + objectName;
        } catch (Exception e) {
            log.error("上传文件到 Minio 失败", e);
            throw new BusinessException(500, "文件上传失败");
        }
    }
}

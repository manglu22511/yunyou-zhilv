package com.cykj.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 行程单导出结果
 *
 * <p>承载导出的文档内容（PDF/Markdown 字节流）与下载文件名，
 * 由控制器写入响应体的同时设置 Content-Disposition。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PlanExportVO {

    /** 导出的文档字节内容（PDF 或 Markdown UTF-8 编码） */
    private byte[] content;

    /** 下载文件名，格式：行程名称_YYYYMMDD.后缀 */
    private String filename;
}

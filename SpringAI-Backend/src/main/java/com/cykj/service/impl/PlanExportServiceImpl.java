package com.cykj.service.impl;

import com.cykj.dto.PlanExportVO;
import com.cykj.dto.PlanResultVO;
import com.cykj.exception.BusinessException;
import com.cykj.service.PlanExportService;
import com.cykj.service.PlanService;
import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 行程单导出服务实现
 *
 * <p>复用 {@link PlanService#getPlanResult} 加载规划（包含登录与归属校验），
 * 再将完整规划内容整理为 Markdown / PDF 文档。
 */
@Service
public class PlanExportServiceImpl implements PlanExportService {

    /** 导出日期格式化器（用于文件名，格式：YYYYMMDD） */
    private static final DateTimeFormatter FILE_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    /** 生成时间格式化器（用于文档内的导出时间） */
    private static final DateTimeFormatter DATETIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /** 文件名中的非法字符（Windows 不允许 \ / : * ? " < > | 与空白） */
    private static final String ILLEGAL_FILENAME_CHARS = "[\\\\/:*?\"<>|\\s]+";

    @Autowired
    private PlanService planService;

    @Override
    public PlanExportVO exportPlan(Long planId, String format) {
        PlanResultVO result = planService.getPlanResult(planId);
        String suffix;
        byte[] content;
        if ("md".equalsIgnoreCase(format)) {
            suffix = "md";
            content = buildMarkdown(result).getBytes(StandardCharsets.UTF_8);
        } else {
            // 默认导出 PDF
            suffix = "pdf";
            try {
                content = buildPdf(result);
            } catch (IOException | DocumentException e) {
                throw new BusinessException(500, "PDF 生成失败：" + e.getMessage());
            }
        }
        String title = safe(result.getTripTitle(), "旅行行程单");
        String filename = cleanFilename(title) + "_" + LocalDateTime.now().format(FILE_DATE_FMT) + "." + suffix;
        return new PlanExportVO(content, filename);
    }

    // ==================== Markdown 生成 ====================

    /**
     * 将完整规划整理为 Markdown 文档
     */
    private String buildMarkdown(PlanResultVO r) {
        StringBuilder sb = new StringBuilder();
        // 标题
        sb.append("# ").append(safe(r.getTripTitle(), "旅行行程单")).append("\n\n");
        sb.append("> 导出时间：").append(LocalDateTime.now().format(DATETIME_FMT)).append("\n\n");

        // 一、行程概览
        sb.append("## 一、行程概览\n\n");
        sb.append("- **目的地**：").append(safe(joinLocations(r.getLocations()), "—")).append("\n");
        sb.append("- **日期范围**：").append(safe(r.getDateRange(), "—")).append("\n");
        int days = r.getDailyItinerary() == null ? 0 : r.getDailyItinerary().size();
        sb.append("- **行程天数**：").append(days).append(" 天\n");
        if (r.getBudget() != null) {
            PlanResultVO.BudgetVO b = r.getBudget();
            int total = nvl(b.getTickets()) + nvl(b.getHotel()) + nvl(b.getFood()) + nvl(b.getTransport());
            sb.append("- **总预算**：").append(total).append(" 元（门票 ")
                    .append(nvl(b.getTickets())).append(" / 住宿 ").append(nvl(b.getHotel()))
                    .append(" / 餐饮 ").append(nvl(b.getFood())).append(" / 交通 ").append(nvl(b.getTransport())).append("）\n");
        }
        sb.append("\n");

        // 二、每日行程
        sb.append("## 二、每日行程安排\n\n");
        if (r.getDailyItinerary() != null) {
            for (PlanResultVO.ItineraryDayVO day : r.getDailyItinerary()) {
                if (day == null) {
                    continue;
                }
                sb.append("### Day ").append(day.getDay() == null ? "" : day.getDay())
                        .append(" · ").append(safe(day.getTitle(), "当日行程"))
                        .append(day.getDate() != null ? "（" + day.getDate() + "）" : "")
                        .append("\n\n");

                // 景点安排
                sb.append("**景点安排**\n\n");
                List<PlanResultVO.ItineraryAttractionVO> attrs = day.getAttractions();
                if (attrs != null && !attrs.isEmpty()) {
                    for (PlanResultVO.ItineraryAttractionVO a : attrs) {
                        if (a == null) {
                            continue;
                        }
                        sb.append("1. **").append(safe(a.getName(), "景点")).append("**");
                        if (a.getAddress() != null && !a.getAddress().isBlank()) {
                            sb.append("（").append(a.getAddress()).append("）");
                        }
                        sb.append("\n");
                    }
                } else {
                    sb.append("—\n");
                }
                sb.append("\n");

                // 餐饮建议
                sb.append("**餐饮建议**\n\n");
                sb.append(buildFoodMarkdown(day)).append("\n\n");

                // 住宿安排
                sb.append("**住宿安排**\n\n").append(safe(day.getAccommodation(), "—")).append("\n\n");

                // 交通方式
                sb.append("**交通方式**\n\n");
                sb.append(buildTransportMarkdown(day)).append("\n\n");

                // 旅行建议
                sb.append("**旅行建议**\n\n").append(safe(day.getTips(), "—")).append("\n\n");
            }
        }

        // 三、旅行提示
        sb.append("## 三、旅行提示\n\n").append(safe(r.getTravelTips(), "—")).append("\n");
        return sb.toString();
    }

    /**
     * 餐饮部分 Markdown：优先结构化餐馆列表，缺失时回退字符串
     */
    private String buildFoodMarkdown(PlanResultVO.ItineraryDayVO day) {
        List<PlanResultVO.RestaurantVO> list = day.getRestaurants();
        if (list != null && !list.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (PlanResultVO.RestaurantVO r : list) {
                if (r == null) {
                    continue;
                }
                sb.append("- **").append(safe(r.getName(), "餐馆")).append("**");
                if (r.getAvgPrice() != null && !r.getAvgPrice().isBlank()) {
                    sb.append("（人均 ").append(r.getAvgPrice()).append("）");
                }
                sb.append("\n");
                if (r.getAddress() != null && !r.getAddress().isBlank()) {
                    sb.append("  - 地址：").append(r.getAddress()).append("\n");
                }
                if (r.getRecommend() != null && !r.getRecommend().isBlank()) {
                    sb.append("  - 推荐：").append(r.getRecommend()).append("\n");
                }
            }
            return sb.toString();
        }
        return safe(day.getFood(), "—");
    }

    /**
     * 交通部分 Markdown：优先结构化交通段表格，缺失时回退字符串
     */
    private String buildTransportMarkdown(PlanResultVO.ItineraryDayVO day) {
        List<PlanResultVO.TransportSegmentVO> list = day.getTransportSegments();
        if (list != null && !list.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            sb.append("| 出发地 | 目的地 | 交通方式 | 路线详情 | 预计耗时 | 费用 | 注意事项 |\n");
            sb.append("| --- | --- | --- | --- | --- | --- | --- |\n");
            for (PlanResultVO.TransportSegmentVO t : list) {
                if (t == null) {
                    continue;
                }
                sb.append("| ").append(escapeMdCell(safe(t.getOrigin(), "—")))
                        .append(" | ").append(escapeMdCell(safe(t.getDestination(), "—")))
                        .append(" | ").append(escapeMdCell(safe(t.getMode(), "—")))
                        .append(" | ").append(escapeMdCell(safe(t.getDetails(), "—")))
                        .append(" | ").append(escapeMdCell(safe(t.getDuration(), "—")))
                        .append(" | ").append(escapeMdCell(safe(t.getCost(), "—")))
                        .append(" | ").append(escapeMdCell(safe(t.getNotice(), "—")))
                        .append(" |\n");
            }
            return sb.toString();
        }
        return safe(day.getTransport(), "—");
    }

    /**
     * Markdown 表格单元格转义：将竖线替换为全角竖线，避免破坏表格结构
     */
    private String escapeMdCell(String s) {
        return s.replace("|", "｜");
    }

    // ==================== PDF 生成 ====================

    /**
     * 将完整规划整理为 PDF 文档（A4 竖版）
     */
    private byte[] buildPdf(PlanResultVO r) throws IOException, DocumentException {
        BaseFont bf = createCjkBaseFont();
        Font titleFont = new Font(bf, 20, Font.BOLD, new Color(0x1F, 0x29, 0x37));
        Font h2Font = new Font(bf, 15, Font.BOLD, new Color(0x40, 0x9E, 0xFF));
        Font h3Font = new Font(bf, 12, Font.BOLD, new Color(0x1F, 0x29, 0x37));
        Font bodyFont = new Font(bf, 10.5f, Font.NORMAL, new Color(0x33, 0x33, 0x33));
        Font labelFont = new Font(bf, 10.5f, Font.BOLD, new Color(0x1F, 0x29, 0x37));
        Font headerFont = new Font(bf, 9f, Font.BOLD, Color.WHITE);
        Font cellFont = new Font(bf, 8.5f, Font.NORMAL, new Color(0x33, 0x33, 0x33));

        Document document = new Document(PageSize.A4, 50, 50, 56, 56);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfWriter.getInstance(document, out);
        document.open();

        // 标题
        Paragraph title = new Paragraph(safe(r.getTripTitle(), "旅行行程单"), titleFont);
        title.setAlignment(Element.ALIGN_CENTER);
        title.setSpacingAfter(6);
        document.add(title);
        // 导出时间
        Paragraph genTime = new Paragraph("导出时间：" + LocalDateTime.now().format(DATETIME_FMT),
                new Font(bf, 9, Font.NORMAL, new Color(0x99, 0x99, 0x99)));
        genTime.setAlignment(Element.ALIGN_CENTER);
        genTime.setSpacingAfter(16);
        document.add(genTime);

        // 一、行程概览
        document.add(paragraph("一、行程概览", h2Font, 10));
        StringBuilder overview = new StringBuilder();
        overview.append("目的地：").append(safe(joinLocations(r.getLocations()), "—")).append("\n");
        overview.append("日期范围：").append(safe(r.getDateRange(), "—")).append("\n");
        int days = r.getDailyItinerary() == null ? 0 : r.getDailyItinerary().size();
        overview.append("行程天数：").append(days).append(" 天\n");
        if (r.getBudget() != null) {
            PlanResultVO.BudgetVO b = r.getBudget();
            int total = nvl(b.getTickets()) + nvl(b.getHotel()) + nvl(b.getFood()) + nvl(b.getTransport());
            overview.append("总预算：").append(total).append(" 元（门票 ").append(nvl(b.getTickets()))
                    .append(" / 住宿 ").append(nvl(b.getHotel()))
                    .append(" / 餐饮 ").append(nvl(b.getFood()))
                    .append(" / 交通 ").append(nvl(b.getTransport())).append("）");
        }
        document.add(paragraph(overview.toString(), bodyFont, 4));
        document.add(new Paragraph(Chunk.NEWLINE));

        // 二、每日行程
        document.add(paragraph("二、每日行程安排", h2Font, 10));
        if (r.getDailyItinerary() != null) {
            for (PlanResultVO.ItineraryDayVO day : r.getDailyItinerary()) {
                if (day == null) {
                    continue;
                }
                // Day 标题
                String dayTitle = "Day " + (day.getDay() == null ? "" : day.getDay())
                        + " · " + safe(day.getTitle(), "当日行程")
                        + (day.getDate() != null ? "（" + day.getDate() + "）" : "");
                document.add(paragraph(dayTitle, h3Font, 8));

                // 景点安排
                document.add(paragraph("景点安排", labelFont, 4));
                List<PlanResultVO.ItineraryAttractionVO> attrs = day.getAttractions();
                if (attrs != null && !attrs.isEmpty()) {
                    for (PlanResultVO.ItineraryAttractionVO a : attrs) {
                        if (a == null) {
                            continue;
                        }
                        StringBuilder line = new StringBuilder("• ").append(safe(a.getName(), "景点"));
                        if (a.getAddress() != null && !a.getAddress().isBlank()) {
                            line.append("（").append(a.getAddress()).append("）");
                        }
                        document.add(paragraph(line.toString(), bodyFont, 2));
                    }
                } else {
                    document.add(paragraph("—", bodyFont, 2));
                }

                // 餐饮建议
                document.add(paragraph("餐饮建议", labelFont, 8));
                appendFoodPdf(document, day, bodyFont, labelFont);

                // 住宿安排
                document.add(paragraph("住宿安排", labelFont, 8));
                document.add(paragraph(safe(day.getAccommodation(), "—"), bodyFont, 2));

                // 交通方式
                document.add(paragraph("交通方式", labelFont, 8));
                appendTransportPdf(document, day, bodyFont, headerFont, cellFont);

                // 旅行建议
                document.add(paragraph("旅行建议", labelFont, 8));
                document.add(paragraph(safe(day.getTips(), "—"), bodyFont, 2));
                document.add(new Paragraph(Chunk.NEWLINE));
            }
        }

        // 三、旅行提示
        document.add(paragraph("三、旅行提示", h2Font, 10));
        document.add(paragraph(safe(r.getTravelTips(), "—"), bodyFont, 4));

        document.close();
        return out.toByteArray();
    }

    /**
     * 餐饮部分 PDF：优先结构化餐馆列表，缺失时回退字符串
     */
    private void appendFoodPdf(Document document, PlanResultVO.ItineraryDayVO day, Font body, Font label)
            throws DocumentException {
        List<PlanResultVO.RestaurantVO> list = day.getRestaurants();
        if (list != null && !list.isEmpty()) {
            for (PlanResultVO.RestaurantVO res : list) {
                if (res == null) {
                    continue;
                }
                StringBuilder line = new StringBuilder("• ").append(safe(res.getName(), "餐馆"));
                if (res.getAvgPrice() != null && !res.getAvgPrice().isBlank()) {
                    line.append("（人均 ").append(res.getAvgPrice()).append("）");
                }
                document.add(paragraph(line.toString(), body, 2));
                if (res.getAddress() != null && !res.getAddress().isBlank()) {
                    document.add(paragraph("    地址：" + res.getAddress(), body, 1));
                }
                if (res.getRecommend() != null && !res.getRecommend().isBlank()) {
                    document.add(paragraph("    推荐：" + res.getRecommend(), body, 1));
                }
            }
        } else {
            document.add(paragraph(safe(day.getFood(), "—"), body, 2));
        }
    }

    /**
     * 交通部分 PDF：优先渲染交通表格，缺失时回退字符串
     */
    private void appendTransportPdf(Document document, PlanResultVO.ItineraryDayVO day,
                                    Font body, Font header, Font cell) throws DocumentException {
        List<PlanResultVO.TransportSegmentVO> list = day.getTransportSegments();
        if (list == null || list.isEmpty()) {
            document.add(paragraph(safe(day.getTransport(), "—"), body, 2));
            return;
        }
        PdfPTable table = new PdfPTable(new float[]{60, 60, 48, 150, 48, 38, 88});
        table.setWidthPercentage(100);
        table.setSpacingBefore(4);
        table.setSpacingAfter(6);
        String[] heads = {"出发地", "目的地", "交通方式", "路线详情", "预计耗时", "费用", "注意事项"};
        for (String h : heads) {
            PdfPCell cells = new PdfPCell(new Phrase(h, header));
            cells.setBackgroundColor(new Color(0x40, 0x9E, 0xFF));
            cells.setHorizontalAlignment(Element.ALIGN_CENTER);
            cells.setPadding(4);
            table.addCell(cells);
        }
        for (PlanResultVO.TransportSegmentVO t : list) {
            if (t == null) {
                continue;
            }
            addTableCell(table, t.getOrigin(), cell);
            addTableCell(table, t.getDestination(), cell);
            addTableCell(table, t.getMode(), cell);
            addTableCell(table, t.getDetails(), cell);
            addTableCell(table, t.getDuration(), cell);
            addTableCell(table, t.getCost(), cell);
            addTableCell(table, t.getNotice(), cell);
        }
        document.add(table);
    }

    private void addTableCell(PdfPTable table, String text, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(safe(text, "—"), font));
        cell.setPadding(4);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        table.addCell(cell);
    }

    /**
     * 创建支持中文的 PDF 基础字体
     *
     * <p>优先使用 OpenPDF 内置 CJK 字体（STSong-Light，阅读器端渲染，无需字体文件）；
     * 不可用时回退加载系统中文字体文件（Windows 微软雅黑/宋体、Linux Noto CJK）。
     */
    private BaseFont createCjkBaseFont() {
        try {
            return BaseFont.createFont("STSong-Light", "UniGB-UCS2-H", BaseFont.NOT_EMBEDDED);
        } catch (Exception ignore) {
            String[] candidates = {
                    "C:/Windows/Fonts/msyh.ttc,0",
                    "C:/Windows/Fonts/simsun.ttc,0",
                    "C:/Windows/Fonts/simhei.ttf",
                    "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc,0",
            };
            for (String path : candidates) {
                try {
                    return BaseFont.createFont(path, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
                } catch (Exception ignoreInner) {
                    // 尝试下一个字体
                }
            }
            throw new BusinessException(500, "未找到可用的中文字体，无法生成 PDF");
        }
    }

    // ==================== 通用工具 ====================

    private Paragraph paragraph(String text, Font font, float spacingAfter) {
        Paragraph p = new Paragraph(safe(text, ""), font);
        p.setSpacingAfter(spacingAfter);
        return p;
    }

    private String joinLocations(List<String> locations) {
        if (locations == null || locations.isEmpty()) {
            return "—";
        }
        return String.join("、", locations);
    }

    private int nvl(Integer v) {
        return v == null ? 0 : v;
    }

    private String safe(String s, String fallback) {
        return (s == null || s.isBlank()) ? fallback : s;
    }

    /** 清理文件名中的非法字符（保留中文），如 "厦门5日游: 海边" → "厦门5日游_海边" */
    private String cleanFilename(String name) {
        String cleaned = name.replaceAll(ILLEGAL_FILENAME_CHARS, "_");
        // 去除首尾空白与下划线，避免生成 "./" 或空文件名
        return cleaned.replaceAll("^[_\\s]+|[_\\s]+$", "");
    }
}

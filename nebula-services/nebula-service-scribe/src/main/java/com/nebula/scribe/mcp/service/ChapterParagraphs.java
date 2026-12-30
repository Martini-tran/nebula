package com.nebula.scribe.mcp.service;

import com.nebula.scribe.vo.ChapterDetailVO;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 章节正文精确段落编号工具（与前端分镜台原文锚点 1-indexed 规则严格对齐）
 * 1. 按换行切分非空段落并赋予 1-indexed 精确序号，避免大模型手数空行导致 {@code sourceParagraphs} 错位
 * 2. 供 {@code get_chapter} 与 {@code get_episode_pack} 共用，保证全站段落编号口径 100% 一致
 *
 * @date: 2026-12-30 14:45:00
 * @author xiangqian
 */
public final class ChapterParagraphs {

    private ChapterParagraphs() {
    }

    /**
     * 将章节纯文本切分为 1-indexed 精确段落列表（跳过纯空白行）
     *
     * @param content 章节正文纯文本
     * @return 有序段落列表，每项包含 index（1-indexed）、text、charCount
     */
    public static List<Map<String, Object>> split(String content) {
        if (!StringUtils.hasText(content)) {
            return List.of();
        }
        String[] lines = content.replace("\r\n", "\n").replace('\r', '\n').split("\n");
        List<Map<String, Object>> result = new ArrayList<>();
        int index = 0;
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            index++;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("index", index);
            item.put("text", trimmed);
            item.put("charCount", trimmed.length());
            result.add(item);
        }
        return result;
    }

    /**
     * 将 {@link ChapterDetailVO} 包装为含精确 1-indexed 段落数组的 MCP 返回对象（保留全部原始字段向后兼容）
     *
     * @param chapter 章节详情视图
     * @return 增强后的章节数据映射
     */
    public static Map<String, Object> toStructuredChapter(ChapterDetailVO chapter) {
        List<Map<String, Object>> paragraphs = split(chapter.getContent());
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", chapter.getId());
        map.put("workId", chapter.getWorkId());
        map.put("volumeId", chapter.getVolumeId());
        map.put("title", chapter.getTitle());
        map.put("synopsis", chapter.getSynopsis());
        map.put("status", chapter.getStatus());
        map.put("wordCount", chapter.getWordCount());
        map.put("sortOrder", chapter.getSortOrder());
        map.put("revision", chapter.getRevision());
        map.put("updateTime", chapter.getUpdateTime());
        map.put("content", chapter.getContent());
        map.put("paragraphCount", paragraphs.size());
        map.put("paragraphs", paragraphs);
        return map;
    }
}

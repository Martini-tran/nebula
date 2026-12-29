package com.nebula.scribe.memory;

import com.nebula.common.ai.rag.knowledge.TextChunker;
import com.nebula.scribe.enums.WorkType;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 按作品形态路由的 RAG 切块策略
 * 1. 小说 / IP 世界观（散文流）：按固定字符窗口 + 重叠切块，保证段落语义不断裂
 * 2. 剧本 / 短剧（场次结构流）：优先按「场次/集头」原子切块，避免把同一场戏的场头与对白拦腰斩断；
 *    仅当单场字数过大时再对场内正文做窗口切分，并在每块保留场头上下文
 *
 * @author nebula
 */
public final class ScribeChunkingStrategy {

    /**
     * 剧本/短剧场次与分集标题识别正则（支持中文「第1场 / 第3集 / 场景一 / 【第2场】」、英文「Scene 1 / INT. / EXT.」及 Markdown 二/三级标题）
     */
    private static final Pattern SCENE_HEADER = Pattern.compile(
            "^(?:第[0-9一二三四五六七八九十百千万]+[场集幕]|场景\\s*[0-9一二三四五六七八九十]*|Scene\\s*\\d+|INT\\.|EXT\\.|【第?[0-9一二三四五六七八九十]+[场集]|#{2,3}\\s+).*",
            Pattern.CASE_INSENSITIVE);

    private ScribeChunkingStrategy() {
    }

    /**
     * 按作品形态选择切块策略
     *
     * @param workType   作品形态（可为空，默认按小说处理）
     * @param text       待切块正文
     * @param windowSize 字符窗口大小
     * @param overlap    窗口重叠字符数
     * @return 切片文本列表
     */
    public static List<String> chunk(WorkType workType, String text, int windowSize, int overlap) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        WorkType safeType = workType != null ? workType : WorkType.NOVEL;
        if (!safeType.isStructuredScript()) {
            return TextChunker.chunk(text.trim(), windowSize, overlap);
        }
        return chunkByScenes(text.trim(), windowSize, overlap);
    }

    /**
     * 剧本/短剧场次原子切块：未检测到场头时自动回退到窗口切块
     */
    private static List<String> chunkByScenes(String text, int windowSize, int overlap) {
        String[] lines = text.split("\\r?\\n");
        List<String> sceneBlocks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int sceneHeaderCount = 0;

        for (String line : lines) {
            String trimmed = line.trim();
            if (SCENE_HEADER.matcher(trimmed).matches()) {
                sceneHeaderCount++;
                if (!current.isEmpty()) {
                    String block = current.toString().trim();
                    if (!block.isEmpty()) {
                        sceneBlocks.add(block);
                    }
                    current.setLength(0);
                }
            }
            if (!current.isEmpty()) {
                current.append('\n');
            }
            current.append(line);
        }
        if (!current.isEmpty()) {
            String block = current.toString().trim();
            if (!block.isEmpty()) {
                sceneBlocks.add(block);
            }
        }

        // 无场次标记时退回普通窗口切块
        if (sceneHeaderCount == 0) {
            return TextChunker.chunk(text, windowSize, overlap);
        }

        int maxAtomicScene = Math.max(windowSize * 2, 1000);
        List<String> result = new ArrayList<>();
        for (String block : sceneBlocks) {
            if (block.length() <= maxAtomicScene) {
                result.add(block);
                continue;
            }
            // 超长单场：提取首行场头，对其余正文做窗口切块并在每个子块前保留场头
            int nl = block.indexOf('\n');
            if (nl <= 0 || nl >= block.length() - 1) {
                result.addAll(TextChunker.chunk(block, windowSize, overlap));
                continue;
            }
            String header = block.substring(0, nl).trim();
            String body = block.substring(nl + 1).trim();
            int bodyWindow = Math.max(120, windowSize - header.length() - 2);
            List<String> subChunks = TextChunker.chunk(body, bodyWindow, Math.min(overlap, bodyWindow / 2));
            for (String sub : subChunks) {
                result.add(header + "\n" + sub);
            }
        }
        return result;
    }
}

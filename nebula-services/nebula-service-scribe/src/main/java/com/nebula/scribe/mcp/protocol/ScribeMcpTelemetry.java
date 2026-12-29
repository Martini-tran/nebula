package com.nebula.scribe.mcp.protocol;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 写作台 MCP 工具调用观测与 Token 统计组件
 * 1. 无侵入记录外部 Agent（Claude Code / Codex / Gemini CLI）调用每个 MCP 工具的次数、耗时、失败率与返回体估算 Token
 * 2. 维护有界内存环形队列（最近 100 条调用轨迹）与按工具聚合指标，通过 {@code GET /mcp/metrics} 输出观测快照
 *
 * @author nebula
 */
@Component
public class ScribeMcpTelemetry {

    private static final int MAX_RECENT_EVENTS = 100;

    private final ConcurrentHashMap<String, ToolCounters> countersByTool = new ConcurrentHashMap<>();
    private final Deque<ToolCallEvent> recentEvents = new ConcurrentLinkedDeque<>();
    private final AtomicInteger recentSize = new AtomicInteger(0);
    private final AtomicLong totalCalls = new AtomicLong(0);
    private final AtomicLong totalErrors = new AtomicLong(0);
    private final AtomicLong totalEstimatedTokens = new AtomicLong(0);

    /**
     * 记录单次 MCP 工具调用
     *
     * @param toolName       工具名
     * @param success        是否成功
     * @param elapsedMs      耗时（毫秒）
     * @param responseChars  返回文本字符数
     * @param errorMessage   失败时的简要原因（成功时为 null）
     */
    public void record(String toolName, boolean success, long elapsedMs, int responseChars, String errorMessage) {
        String safeName = toolName != null ? toolName : "unknown";
        long safeElapsed = Math.max(0L, elapsedMs);
        int estTokens = responseChars <= 0 ? 0 : Math.max(1, (int) Math.ceil(responseChars / 1.4));

        totalCalls.incrementAndGet();
        if (!success) {
            totalErrors.incrementAndGet();
        }
        totalEstimatedTokens.addAndGet(estTokens);

        ToolCounters c = countersByTool.computeIfAbsent(safeName, ignored -> new ToolCounters());
        c.calls.incrementAndGet();
        if (!success) {
            c.errors.incrementAndGet();
        }
        c.totalElapsedMs.addAndGet(safeElapsed);
        c.totalEstimatedTokens.addAndGet(estTokens);

        recentEvents.addFirst(new ToolCallEvent(
                safeName,
                success,
                safeElapsed,
                estTokens,
                errorMessage,
                Instant.now().toString()));
        if (recentSize.incrementAndGet() > MAX_RECENT_EVENTS) {
            if (recentEvents.pollLast() != null) {
                recentSize.decrementAndGet();
            }
        }
    }

    /**
     * 输出当前 MCP 调用指标与最近轨迹快照
     *
     * @param recentLimit 返回最近轨迹条数上限（默认 20）
     * @return 结构化观测快照
     */
    public Map<String, Object> snapshot(int recentLimit) {
        int safeLimit = Math.max(1, Math.min(recentLimit, MAX_RECENT_EVENTS));
        List<Map<String, Object>> byTool = countersByTool.entrySet().stream()
                .sorted(Comparator.comparingLong((Map.Entry<String, ToolCounters> e) -> e.getValue().calls.get()).reversed())
                .map(e -> {
                    ToolCounters c = e.getValue();
                    long calls = c.calls.get();
                    long errors = c.errors.get();
                    long elapsed = c.totalElapsedMs.get();
                    long tokens = c.totalEstimatedTokens.get();
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("tool", e.getKey());
                    row.put("calls", calls);
                    row.put("errors", errors);
                    row.put("avgElapsedMs", calls > 0 ? Math.round((double) elapsed / calls) : 0L);
                    row.put("totalEstimatedTokens", tokens);
                    row.put("avgEstimatedTokens", calls > 0 ? Math.round((double) tokens / calls) : 0L);
                    return row;
                })
                .toList();

        List<ToolCallEvent> recent = new ArrayList<>(safeLimit);
        int count = 0;
        for (ToolCallEvent ev : recentEvents) {
            recent.add(ev);
            if (++count >= safeLimit) {
                break;
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("totalCalls", totalCalls.get());
        out.put("totalErrors", totalErrors.get());
        out.put("totalEstimatedTokens", totalEstimatedTokens.get());
        out.put("tools", byTool);
        out.put("recentCalls", recent);
        return out;
    }

    private static final class ToolCounters {
        final AtomicLong calls = new AtomicLong(0);
        final AtomicLong errors = new AtomicLong(0);
        final AtomicLong totalElapsedMs = new AtomicLong(0);
        final AtomicLong totalEstimatedTokens = new AtomicLong(0);
    }

    /**
     * 单次工具调用轨迹记录
     */
    public record ToolCallEvent(
            String tool,
            boolean success,
            long elapsedMs,
            int estimatedTokens,
            String error,
            String timestamp
    ) {
    }
}

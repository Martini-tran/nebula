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
 * 1. 无侵入记录外部 Agent 调用每个 MCP 工具的次数、耗时、失败率与返回体估算 Token
 * 2. 维护全局与按作者 {@code userId} 隔离的双层指标桶：普通作者仅可查看本人观测数据，管理员可查看全站汇总
 *
 * @date: 2026-12-27 21:00:00
 * @author xiangqian
 */
@Component
public class ScribeMcpTelemetry {

    /**
     * 每个统计桶保留的最近调用事件上限
     */
    private static final int MAX_RECENT_EVENTS = 100;

    /**
     * 全局聚合统计桶（供管理员查看）
     */
    private final MetricsBucket globalBucket = new MetricsBucket();

    /**
     * 按作者 ID 隔离的统计桶（供普通作者查看本人调用统计与轨迹）
     */
    private final ConcurrentHashMap<Long, MetricsBucket> bucketsByUser = new ConcurrentHashMap<>();

    /**
     * 记录单次 MCP 工具调用（带作者 ID 隔离维度）
     *
     * @param userId        调用所属作者 ID（为空时仅计入全局桶）
     * @param toolName      工具名
     * @param success       是否成功
     * @param elapsedMs     耗时（毫秒）
     * @param responseChars 返回文本字符数
     * @param errorMessage  失败时的简要原因（成功时为 null）
     */
    public void record(Long userId, String toolName, boolean success, long elapsedMs, int responseChars, String errorMessage) {
        String safeName = toolName != null ? toolName : "unknown";
        long safeElapsed = Math.max(0L, elapsedMs);
        int estTokens = responseChars <= 0 ? 0 : Math.max(1, (int) Math.ceil(responseChars / 1.4));
        ToolCallEvent event = new ToolCallEvent(
                safeName,
                success,
                safeElapsed,
                estTokens,
                errorMessage,
                Instant.now().toString());

        globalBucket.record(event);
        if (userId != null) {
            bucketsByUser.computeIfAbsent(userId, ignored -> new MetricsBucket()).record(event);
        }
    }

    /**
     * 兼容重载：记录单次 MCP 工具调用（无作者上下文）
     *
     * @param toolName      工具名
     * @param success       是否成功
     * @param elapsedMs     耗时（毫秒）
     * @param responseChars 返回文本字符数
     * @param errorMessage  失败简要原因
     */
    public void record(String toolName, boolean success, long elapsedMs, int responseChars, String errorMessage) {
        record(null, toolName, success, elapsedMs, responseChars, errorMessage);
    }

    /**
     * 输出全站聚合 MCP 调用指标快照（仅限管理员调用）
     *
     * @param recentLimit 返回最近轨迹条数上限
     * @return 结构化观测快照
     */
    public Map<String, Object> snapshot(int recentLimit) {
        Map<String, Object> out = globalBucket.snapshot(recentLimit);
        out.put("scope", "global");
        return out;
    }

    /**
     * 输出指定作者隔离的 MCP 调用指标快照
     *
     * @param userId      作者 ID
     * @param recentLimit 返回最近轨迹条数上限
     * @return 作者专属观测快照
     */
    public Map<String, Object> snapshotForUser(Long userId, int recentLimit) {
        MetricsBucket bucket = userId == null ? null : bucketsByUser.get(userId);
        Map<String, Object> out = bucket != null
                ? bucket.snapshot(recentLimit)
                : emptySnapshot();
        out.put("scope", "user");
        return out;
    }

    /**
     * 构造空观测快照
     *
     * @return 零计数结构
     */
    private static Map<String, Object> emptySnapshot() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("totalCalls", 0L);
        out.put("totalErrors", 0L);
        out.put("totalEstimatedTokens", 0L);
        out.put("tools", List.of());
        out.put("recentCalls", List.of());
        return out;
    }

    /**
     * 独立有界指标统计桶
     */
    private static final class MetricsBucket {

        /**
         * 按工具名聚合计数器
         */
        private final ConcurrentHashMap<String, ToolCounters> countersByTool = new ConcurrentHashMap<>();

        /**
         * 最近调用轨迹环形双端队列
         */
        private final Deque<ToolCallEvent> recentEvents = new ConcurrentLinkedDeque<>();

        /**
         * 当前轨迹条数计数
         */
        private final AtomicInteger recentSize = new AtomicInteger(0);

        /**
         * 累计调用次数
         */
        private final AtomicLong totalCalls = new AtomicLong(0);

        /**
         * 累计失败次数
         */
        private final AtomicLong totalErrors = new AtomicLong(0);

        /**
         * 累计估算返回 Token 数
         */
        private final AtomicLong totalEstimatedTokens = new AtomicLong(0);

        /**
         * 写入一条调用事件
         *
         * @param event 调用事件
         */
        void record(ToolCallEvent event) {
            totalCalls.incrementAndGet();
            if (!event.success()) {
                totalErrors.incrementAndGet();
            }
            totalEstimatedTokens.addAndGet(event.estimatedTokens());

            ToolCounters c = countersByTool.computeIfAbsent(event.tool(), ignored -> new ToolCounters());
            c.calls.incrementAndGet();
            if (!event.success()) {
                c.errors.incrementAndGet();
            }
            c.totalElapsedMs.addAndGet(event.elapsedMs());
            c.totalEstimatedTokens.addAndGet(event.estimatedTokens());

            recentEvents.addFirst(event);
            if (recentSize.incrementAndGet() > MAX_RECENT_EVENTS) {
                if (recentEvents.pollLast() != null) {
                    recentSize.decrementAndGet();
                }
            }
        }

        /**
         * 导出统计快照
         *
         * @param recentLimit 最近事件条数上限
         * @return 聚合快照 Map
         */
        Map<String, Object> snapshot(int recentLimit) {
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
    }

    /**
     * 单工具原子计数器
     */
    private static final class ToolCounters {
        final AtomicLong calls = new AtomicLong(0);
        final AtomicLong errors = new AtomicLong(0);
        final AtomicLong totalElapsedMs = new AtomicLong(0);
        final AtomicLong totalEstimatedTokens = new AtomicLong(0);
    }

    /**
     * 单次工具调用轨迹记录
     *
     * @param tool            工具名称
     * @param success         是否成功
     * @param elapsedMs       执行耗时（毫秒）
     * @param estimatedTokens 返回体估算 Token 数
     * @param error           失败简要原因
     * @param timestamp       调用时间（ISO-8601）
     * @date: 2026-12-27 21:00:00
     * @author xiangqian
     */
    public record ToolCallEvent(
            /**
             * 工具名称
             */
            String tool,
            /**
             * 是否调用成功
             */
            boolean success,
            /**
             * 执行耗时（毫秒）
             */
            long elapsedMs,
            /**
             * 返回体估算 Token 数
             */
            int estimatedTokens,
            /**
             * 失败简要原因（成功时为 null）
             */
            String error,
            /**
             * 调用时间（ISO-8601）
             */
            String timestamp
    ) {
    }
}

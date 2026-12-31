package com.nebula.scribe.enums;

import java.util.Set;

/**
 * 分镜镜头与发行配置受控词表
 * 1. 集中维护景别、运镜、机位、续接方式、剧情节拍、口型模式与变现模式的合法取值集合
 * 2. 提供轻量的取值校验方法，避免接口写入非法词条导致前端视图渲染异常
 *
 * @date: 2026-12-26 17:32:00
 * @author xiangqian
 */
public final class StoryboardVocab {

    /**
     * 合法景别取值集合
     */
    public static final Set<String> SHOT_SIZES = Set.of(
            "extreme_closeup", "closeup", "medium_close", "medium", "full", "wide");

    /**
     * 合法运镜方式取值集合
     */
    public static final Set<String> CAMERA_MOVES = Set.of(
            "static", "push_in", "pull_out", "pan", "follow", "orbit", "handheld");

    /**
     * 合法机位角度取值集合
     */
    public static final Set<String> CAMERA_ANGLES = Set.of(
            "eye", "low", "high", "ots", "dutch");

    /**
     * 合法镜间剪辑续接方式取值集合
     */
    public static final Set<String> CONTINUITIES = Set.of(
            "cut", "carry_tail", "shot_reverse", "j_cut", "l_cut");

    /**
     * 合法短剧剧情节拍取值集合
     */
    public static final Set<String> BEAT_TYPES = Set.of(
            "hook", "setup", "conflict", "twist", "climax", "cliffhanger");

    /**
     * 合法声音与口型驱动模式取值集合
     */
    public static final Set<String> VOICE_MODES = Set.of(
            "lipsync", "vo", "os", "silent");

    /**
     * 合法作品变现模式取值集合
     */
    public static final Set<String> MONETIZATION_MODELS = Set.of(
            "free_ad", "freemium_paywall", "platform_buyout");

    /**
     * 合法抽卡版本素材类型取值集合（含 3D 预演、深度图与首尾帧槽位）
     */
    public static final Set<String> TAKE_KINDS = Set.of(
            "keyframe", "end_frame", "previs_video", "depth_video", "depth_frame0", "pose_video", "video");

    /**
     * 解析抽卡素材类型所属的选定槽位分组
     * 1. {@code keyframe} 与 {@code video} 共用主成片槽位（{@code primary}），兼容现有单选入片逻辑
     * 2. {@code end_frame}/{@code previs_video}/{@code depth_video}/{@code depth_frame0}/{@code pose_video} 按各自类型独立维持选定态
     *
     * @param kind 素材类型编码
     * @return 槽位分组键
     */
    public static String resolveTakeSlotGroup(String kind) {
        if ("keyframe".equals(kind) || "video".equals(kind)) {
            return "primary";
        }
        return kind;
    }

    /**
     * 禁止实例化工具类
     */
    private StoryboardVocab() {
    }
}

package com.nebula.scribe.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.nebula.common.core.constant.HttpStatus;
import com.nebula.common.core.context.UserContext;
import com.nebula.common.core.exception.BizException;
import com.nebula.scribe.ai.ScribeAiGateway;
import com.nebula.scribe.dto.IdeaCreateRequest;
import com.nebula.scribe.dto.IdeaMergeRequest;
import com.nebula.scribe.dto.IdeaNoteAppendRequest;
import com.nebula.scribe.dto.IdeaNoteDTO;
import com.nebula.scribe.dto.IdeaPromotionDTO;
import com.nebula.scribe.dto.IdeaPromotionRecordRequest;
import com.nebula.scribe.dto.IdeaUpdateRequest;
import com.nebula.scribe.entity.ScribeIdea;
import com.nebula.scribe.entity.ScribeWork;
import com.nebula.scribe.enums.IdeaKind;
import com.nebula.scribe.enums.IdeaMaturity;
import com.nebula.scribe.enums.IdeaStatus;
import com.nebula.scribe.mapper.ScribeIdeaMapper;
import com.nebula.scribe.mapper.ScribeWorkMapper;
import com.nebula.scribe.service.ScribeIdeaService;
import com.nebula.scribe.service.ScribeWorkGuard;
import com.nebula.scribe.util.JsonLists;
import com.nebula.scribe.vo.IdeaVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * 写作台灵感池业务服务实现
 * 1. 基于 MyBatis-Plus 维护 {@code scribe_idea} 表，严格校验作者归属与跨作品权限
 * 2. 集成站内 {@link ScribeAiGateway} 实现启发式 AI 追问，模型未启用时自动降级到内置追问模板库
 *
 * @date: 2026-12-31 15:43:00
 * @author xiangqian
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScribeIdeaServiceImpl implements ScribeIdeaService {

    /**
     * 孵化追记 JSON 反序列化类型引用
     */
    private static final TypeReference<List<IdeaNoteDTO>> NOTE_LIST_TYPE = new TypeReference<>() {
    };

    /**
     * 转正记录 JSON 反序列化类型引用
     */
    private static final TypeReference<List<IdeaPromotionDTO>> PROMOTION_LIST_TYPE = new TypeReference<>() {
    };

    /**
     * 合法转正目标类型白名单
     */
    private static final Set<String> VALID_PROMOTE_TARGETS = Set.of("work", "lore", "foreshadowing", "chapter");

    /**
     * AI 追问系统提示词：强调只提一个具体问题，不替作者代写
     */
    private static final String NUDGE_SYSTEM_PROMPT =
            "你是一位克制、敏锐的小说策划编辑。你的职责不是替作者写剧情，而是针对作者当前的灵感碎片，"
                    + "提出 1 个最能推动故事向前走的具体追问（聚焦人物动机、核心冲突、目击视角或代价反转）。"
                    + "严格要求：直接输出 1~2 句中文问题，不超过 80 字，不要寒暄，不要给选项列表，不要替作者编造答案。";

    /**
     * 离线降级启发式追问词库（按类型 + 成熟度分档）
     */
    private static final Map<String, Map<String, List<String>>> FALLBACK_NUDGES = buildFallbackNudges();

    /**
     * 灵感表持久化 Mapper
     */
    private final ScribeIdeaMapper ideaMapper;

    /**
     * 作品表 Mapper（批量回查作品标题）
     */
    private final ScribeWorkMapper workMapper;

    /**
     * 作品归属与管理员权限守卫
     */
    private final ScribeWorkGuard workGuard;

    /**
     * 可选站内大模型网关（未配置密钥时为空或不可用，自动走降级词库）
     */
    @Autowired(required = false)
    private ScribeAiGateway aiGateway;

    /**
     * 按归属、成熟度、类型、状态和关键词查询当前作者的灵感列表
     *
     * @param workId     可选作品ID
     * @param standalone 是否仅查独立脑洞
     * @param maturity   可选成熟度编码
     * @param kind       可选类型编码
     * @param status     可选状态编码
     * @param keyword    可选关键词
     * @return 灵感视图列表
     */
    @Override
    public List<IdeaVO> list(Long workId, Boolean standalone, String maturity, String kind, String status, String keyword) {
        Long userId = requireUserId();
        boolean admin = workGuard.isAdmin(userId);
        if (workId != null) {
            workGuard.requireOwnedWork(workId);
        }

        String safeMaturity = IdeaMaturity.isValid(maturity) ? maturity : null;
        String safeKind = IdeaKind.isValid(kind) ? kind : null;
        String safeStatus = IdeaStatus.isValid(status) ? status : null;

        LambdaQueryWrapper<ScribeIdea> query = new LambdaQueryWrapper<ScribeIdea>()
                .eq(!admin, ScribeIdea::getUserId, userId)
                .eq(workId != null, ScribeIdea::getWorkId, workId)
                .isNull(workId == null && Boolean.TRUE.equals(standalone), ScribeIdea::getWorkId)
                .eq(safeMaturity != null, ScribeIdea::getMaturity, safeMaturity)
                .eq(safeKind != null, ScribeIdea::getKind, safeKind)
                .eq(safeStatus != null, ScribeIdea::getStatus, safeStatus)
                .orderByDesc(ScribeIdea::getPinned)
                .orderByDesc(ScribeIdea::getUpdateTime)
                .orderByDesc(ScribeIdea::getId);

        List<ScribeIdea> rows = ideaMapper.selectList(query);
        Map<Long, String> workTitles = loadWorkTitles(rows);
        List<IdeaVO> result = rows.stream()
                .map(row -> toVO(row, workTitles.get(row.getWorkId())))
                .toList();

        if (!StringUtils.hasText(keyword)) {
            return result;
        }
        String kw = keyword.trim().toLowerCase();
        return result.stream().filter(vo -> matchesKeyword(vo, kw)).toList();
    }

    /**
     * 获取单条灵感详情
     *
     * @param ideaId 灵感主键ID
     * @return 灵感视图
     */
    @Override
    public IdeaVO detail(Long ideaId) {
        ScribeIdea idea = requireOwnedIdea(ideaId);
        return toVO(idea, loadSingleWorkTitle(idea.getWorkId()));
    }

    /**
     * 新建灵感条目（零摩擦捕获）
     *
     * @param req 新建请求
     * @return 新建后的灵感视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public IdeaVO create(IdeaCreateRequest req) {
        Long userId = requireUserId();
        String content = trimRequired(req.getContent(), "想法内容不能为空");
        String workTitle = null;
        if (req.getWorkId() != null) {
            ScribeWork work = workGuard.requireOwnedWork(req.getWorkId());
            workTitle = work.getTitle();
        }

        String kind = IdeaKind.isValid(req.getKind()) ? req.getKind() : IdeaKind.inferFromContent(content);
        String maturity = IdeaMaturity.isValid(req.getMaturity()) ? req.getMaturity() : IdeaMaturity.SEED.getCode();

        ScribeIdea entity = new ScribeIdea();
        entity.setUserId(userId);
        entity.setWorkId(req.getWorkId());
        entity.setTitle(trimToNull(req.getTitle()));
        entity.setContent(content);
        entity.setKind(kind);
        entity.setMaturity(maturity);
        entity.setStatus(IdeaStatus.ACTIVE.getCode());
        entity.setTags(JsonLists.write(cleanTags(req.getTags())));
        entity.setPinned(Boolean.TRUE.equals(req.getPinned()));
        ideaMapper.insert(entity);

        ScribeIdea saved = ideaMapper.selectById(entity.getId());
        log.info("灵感已创建, ideaId={}, userId={}, workId={}, kind={}, maturity={}",
                saved.getId(), userId, saved.getWorkId(), saved.getKind(), saved.getMaturity());
        return toVO(saved, workTitle);
    }

    /**
     * 局部更新灵感条目
     *
     * @param ideaId 灵感主键ID
     * @param req    更新请求
     * @return 更新后的灵感视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public IdeaVO update(Long ideaId, IdeaUpdateRequest req) {
        ScribeIdea current = requireOwnedIdea(ideaId);

        String nextTitle = req.getTitle() != null ? trimToNull(req.getTitle()) : current.getTitle();
        String nextContent = req.getContent() != null
                ? trimRequired(req.getContent(), "想法内容不能为空")
                : current.getContent();

        String nextKind = current.getKind();
        if (req.getKind() != null) {
            if (!IdeaKind.isValid(req.getKind())) {
                throw new BizException(HttpStatus.BAD_REQUEST, "不支持的灵感类型：" + req.getKind());
            }
            nextKind = req.getKind();
        }

        String nextMaturity = current.getMaturity();
        if (req.getMaturity() != null) {
            if (!IdeaMaturity.isValid(req.getMaturity())) {
                throw new BizException(HttpStatus.BAD_REQUEST, "不支持的成熟度取值：" + req.getMaturity());
            }
            nextMaturity = req.getMaturity();
        }

        String nextStatus = current.getStatus();
        if (req.getStatus() != null) {
            if (!IdeaStatus.isValid(req.getStatus())) {
                throw new BizException(HttpStatus.BAD_REQUEST, "不支持的状态取值：" + req.getStatus());
            }
            nextStatus = req.getStatus();
        }

        Long nextWorkId = current.getWorkId();
        String workTitle = null;
        if (Boolean.TRUE.equals(req.getClearWorkId())) {
            nextWorkId = null;
        } else if (req.getWorkId() != null) {
            ScribeWork work = workGuard.requireOwnedWork(req.getWorkId());
            nextWorkId = work.getId();
            workTitle = work.getTitle();
        } else if (nextWorkId != null) {
            workTitle = loadSingleWorkTitle(nextWorkId);
        }

        String nextTags = req.getTags() != null ? JsonLists.write(cleanTags(req.getTags())) : current.getTags();
        Boolean nextPinned = req.getPinned() != null ? req.getPinned() : Boolean.TRUE.equals(current.getPinned());

        LambdaUpdateWrapper<ScribeIdea> wrapper = new LambdaUpdateWrapper<ScribeIdea>()
                .eq(ScribeIdea::getId, current.getId())
                .set(ScribeIdea::getWorkId, nextWorkId)
                .set(ScribeIdea::getTitle, nextTitle)
                .set(ScribeIdea::getContent, nextContent)
                .set(ScribeIdea::getKind, nextKind)
                .set(ScribeIdea::getMaturity, nextMaturity)
                .set(ScribeIdea::getStatus, nextStatus)
                .set(ScribeIdea::getTags, nextTags)
                .set(ScribeIdea::getPinned, nextPinned);
        ideaMapper.update(new ScribeIdea(), wrapper);

        ScribeIdea updated = ideaMapper.selectById(current.getId());
        log.info("灵感已更新, ideaId={}, maturity={}, status={}, workId={}",
                updated.getId(), updated.getMaturity(), updated.getStatus(), updated.getWorkId());
        return toVO(updated, workTitle);
    }

    /**
     * 逻辑删除灵感条目
     *
     * @param ideaId 灵感主键ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long ideaId) {
        ScribeIdea current = requireOwnedIdea(ideaId);
        ideaMapper.update(new ScribeIdea(), new LambdaUpdateWrapper<ScribeIdea>()
                .eq(ScribeIdea::getId, current.getId())
                .set(ScribeIdea::getDeleteTime, LocalDateTime.now()));
        ideaMapper.deleteById(current.getId());
        log.info("灵感已删除, ideaId={}, userId={}", current.getId(), current.getUserId());
    }

    /**
     * 推进成熟度一级
     *
     * @param ideaId 灵感主键ID
     * @return 更新后的灵感视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public IdeaVO advanceMaturity(Long ideaId) {
        ScribeIdea current = requireOwnedIdea(ideaId);
        String nextMaturity = IdeaMaturity.nextCode(current.getMaturity());
        ideaMapper.update(new ScribeIdea(), new LambdaUpdateWrapper<ScribeIdea>()
                .eq(ScribeIdea::getId, current.getId())
                .set(ScribeIdea::getMaturity, nextMaturity));
        ScribeIdea updated = ideaMapper.selectById(current.getId());
        log.info("灵感成熟度推进, ideaId={}, from={}, to={}", current.getId(), current.getMaturity(), nextMaturity);
        return toVO(updated, loadSingleWorkTitle(updated.getWorkId()));
    }

    /**
     * 追加孵化追记或追问记录，可选同时推进成熟度
     *
     * @param ideaId 灵感主键ID
     * @param req    追记请求
     * @return 更新后的灵感视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public IdeaVO appendNote(Long ideaId, IdeaNoteAppendRequest req) {
        ScribeIdea current = requireOwnedIdea(ideaId);
        String text = trimRequired(req.getContent(), "记录内容不能为空");
        String role = "ai_prompt".equals(req.getRole()) ? "ai_prompt" : "user";

        List<IdeaNoteDTO> notes = new ArrayList<>(JsonLists.readObjects(current.getNotes(), NOTE_LIST_TYPE));
        notes.add(new IdeaNoteDTO(newShortId("note"), role, text, Instant.now().toString()));

        String nextMaturity = Boolean.TRUE.equals(req.getAutoAdvance())
                ? IdeaMaturity.nextCode(current.getMaturity())
                : current.getMaturity();

        ideaMapper.update(new ScribeIdea(), new LambdaUpdateWrapper<ScribeIdea>()
                .eq(ScribeIdea::getId, current.getId())
                .set(ScribeIdea::getNotes, JsonLists.writeObjects(notes))
                .set(ScribeIdea::getMaturity, nextMaturity));

        ScribeIdea updated = ideaMapper.selectById(current.getId());
        log.info("灵感追加追记, ideaId={}, role={}, autoAdvance={}, maturity={}",
                current.getId(), role, Boolean.TRUE.equals(req.getAutoAdvance()), nextMaturity);
        return toVO(updated, loadSingleWorkTitle(updated.getWorkId()));
    }

    /**
     * 删除灵感下的单条孵化记录
     *
     * @param ideaId 灵感主键ID
     * @param noteId 追记唯一标识
     * @return 更新后的灵感视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public IdeaVO removeNote(Long ideaId, String noteId) {
        ScribeIdea current = requireOwnedIdea(ideaId);
        List<IdeaNoteDTO> notes = JsonLists.readObjects(current.getNotes(), NOTE_LIST_TYPE).stream()
                .filter(n -> !Objects.equals(n.getId(), noteId))
                .toList();
        ideaMapper.update(new ScribeIdea(), new LambdaUpdateWrapper<ScribeIdea>()
                .eq(ScribeIdea::getId, current.getId())
                .set(ScribeIdea::getNotes, JsonLists.writeObjects(notes)));
        ScribeIdea updated = ideaMapper.selectById(current.getId());
        return toVO(updated, loadSingleWorkTitle(updated.getWorkId()));
    }

    /**
     * 生成一句启发式 AI 追问并落库到当前灵感的孵化记录
     *
     * @param ideaId 灵感主键ID
     * @return 追加追问后的灵感视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public IdeaVO nudge(Long ideaId) {
        ScribeIdea current = requireOwnedIdea(ideaId);
        List<IdeaNoteDTO> existingNotes = JsonLists.readObjects(current.getNotes(), NOTE_LIST_TYPE);
        String question = generateNudgeQuestion(current, existingNotes);

        IdeaNoteAppendRequest appendReq = new IdeaNoteAppendRequest();
        appendReq.setRole("ai_prompt");
        appendReq.setContent(question);
        appendReq.setAutoAdvance(false);
        return appendNote(ideaId, appendReq);
    }

    /**
     * 记录一次转正沉淀历史，并自动标记灵感为已采用与可写
     *
     * @param ideaId 灵感主键ID
     * @param req    转正记录请求
     * @return 更新后的灵感视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public IdeaVO recordPromotion(Long ideaId, IdeaPromotionRecordRequest req) {
        ScribeIdea current = requireOwnedIdea(ideaId);
        String targetType = trimRequired(req.getTargetType(), "目标类型不能为空");
        if (!VALID_PROMOTE_TARGETS.contains(targetType)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "不支持的转正目标类型：" + targetType);
        }

        Long bindWorkId = current.getWorkId();
        String bindWorkTitle = req.getWorkTitle();
        if (req.getWorkId() != null) {
            ScribeWork work = workGuard.requireOwnedWork(req.getWorkId());
            if (bindWorkId == null) {
                bindWorkId = work.getId();
            }
            if (!StringUtils.hasText(bindWorkTitle)) {
                bindWorkTitle = work.getTitle();
            }
        }

        List<IdeaPromotionDTO> promos = new ArrayList<>(JsonLists.readObjects(current.getPromotions(), PROMOTION_LIST_TYPE));
        promos.add(0, new IdeaPromotionDTO(
                newShortId("promo"),
                targetType,
                req.getTargetId().trim(),
                req.getTargetLabel().trim(),
                req.getWorkId(),
                trimToNull(bindWorkTitle),
                Instant.now().toString()
        ));

        ideaMapper.update(new ScribeIdea(), new LambdaUpdateWrapper<ScribeIdea>()
                .eq(ScribeIdea::getId, current.getId())
                .set(ScribeIdea::getWorkId, bindWorkId)
                .set(ScribeIdea::getStatus, IdeaStatus.USED.getCode())
                .set(ScribeIdea::getMaturity, IdeaMaturity.READY.getCode())
                .set(ScribeIdea::getPromotions, JsonLists.writeObjects(promos)));

        ScribeIdea updated = ideaMapper.selectById(current.getId());
        log.info("灵感已记录转正, ideaId={}, targetType={}, targetId={}",
                current.getId(), targetType, req.getTargetId());
        return toVO(updated, loadSingleWorkTitle(updated.getWorkId()));
    }

    /**
     * 碰撞合并 2 条及以上零散灵感，生成更高成熟度的新想法
     *
     * @param req 合并请求
     * @return 新建的融合灵感视图
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public IdeaVO merge(IdeaMergeRequest req) {
        Long userId = requireUserId();
        List<Long> sourceIds = JsonLists.cleanLongs(req.getSourceIds());
        if (sourceIds.size() < 2) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请至少选择 2 条不同灵感进行碰撞合并");
        }

        List<ScribeIdea> sources = new ArrayList<>();
        Set<String> mergedTags = new LinkedHashSet<>();
        for (Long sourceId : sourceIds) {
            ScribeIdea src = requireOwnedIdea(sourceId);
            sources.add(src);
            mergedTags.addAll(JsonLists.read(src.getTags()));
        }

        String workTitle = null;
        if (req.getWorkId() != null) {
            ScribeWork work = workGuard.requireOwnedWork(req.getWorkId());
            workTitle = work.getTitle();
        }

        String content = trimRequired(req.getContent(), "合并后的想法正文不能为空");
        String kind = IdeaKind.isValid(req.getKind()) ? req.getKind() : IdeaKind.PLOT.getCode();
        String maturity = IdeaMaturity.isValid(req.getMaturity()) ? req.getMaturity() : IdeaMaturity.SCENE.getCode();

        String sourceSummary = sources.stream()
                .map(s -> "「" + (StringUtils.hasText(s.getTitle())
                        ? s.getTitle()
                        : s.getContent().substring(0, Math.min(16, s.getContent().length()))) + "」")
                .reduce((a, b) -> a + " + " + b)
                .orElse("");
        IdeaNoteDTO originNote = new IdeaNoteDTO(
                newShortId("note"),
                "user",
                "由 " + sources.size() + " 条灵感碰撞合并：" + sourceSummary,
                Instant.now().toString()
        );

        ScribeIdea merged = new ScribeIdea();
        merged.setUserId(userId);
        merged.setWorkId(req.getWorkId());
        merged.setTitle(StringUtils.hasText(req.getTitle()) ? req.getTitle().trim() : "灵感碰撞融合");
        merged.setContent(content);
        merged.setKind(kind);
        merged.setMaturity(maturity);
        merged.setStatus(IdeaStatus.ACTIVE.getCode());
        merged.setTags(JsonLists.write(new ArrayList<>(mergedTags)));
        merged.setPinned(false);
        merged.setNotes(JsonLists.writeObjects(List.of(originNote)));
        merged.setMergedFromIds(JsonLists.writeLongs(sourceIds));
        ideaMapper.insert(merged);

        boolean archiveSources = req.getArchiveSources() == null || Boolean.TRUE.equals(req.getArchiveSources());
        if (archiveSources) {
            ideaMapper.update(new ScribeIdea(), new LambdaUpdateWrapper<ScribeIdea>()
                    .in(ScribeIdea::getId, sourceIds)
                    .set(ScribeIdea::getStatus, IdeaStatus.ARCHIVED.getCode()));
        }

        ScribeIdea saved = ideaMapper.selectById(merged.getId());
        log.info("灵感碰撞合并完成, mergedId={}, sourceCount={}, archiveSources={}",
                saved.getId(), sourceIds.size(), archiveSources);
        return toVO(saved, workTitle);
    }

    /**
     * 生成追问文案：优先调用站内大模型，不可用或失败时自动回退至启发式模板
     *
     * @param idea          当前灵感实体
     * @param existingNotes 已有孵化记录
     * @return 单句追问文本
     */
    private String generateNudgeQuestion(ScribeIdea idea, List<IdeaNoteDTO> existingNotes) {
        if (aiGateway != null && aiGateway.isAvailable()) {
            try {
                StringBuilder prompt = new StringBuilder();
                prompt.append("类型：").append(idea.getKind()).append("\n");
                prompt.append("当前成熟度：").append(idea.getMaturity()).append("\n");
                if (StringUtils.hasText(idea.getTitle())) {
                    prompt.append("标题：").append(idea.getTitle()).append("\n");
                }
                prompt.append("想法正文：").append(idea.getContent()).append("\n");
                if (!existingNotes.isEmpty()) {
                    prompt.append("已有孵化记录：\n");
                    int start = Math.max(0, existingNotes.size() - 4);
                    for (int i = start; i < existingNotes.size(); i++) {
                        IdeaNoteDTO note = existingNotes.get(i);
                        prompt.append("- [").append(note.getRole()).append("] ").append(note.getContent()).append("\n");
                    }
                }
                prompt.append("请给出一句与上面已有追问不重复的新追问，帮助作者把想法往前推进一级。");

                ScribeAiGateway.AiCompletion completion = aiGateway.complete(NUDGE_SYSTEM_PROMPT, prompt.toString(), 0.7, 160);
                if (completion != null && StringUtils.hasText(completion.content())) {
                    return completion.content().trim();
                }
            } catch (Exception e) {
                log.warn("站内模型生成灵感追问失败，降级使用启发式追问库, ideaId={}, err={}", idea.getId(), e.getMessage());
            }
        }
        return pickFallbackNudge(idea.getKind(), idea.getMaturity(), existingNotes);
    }

    /**
     * 从内置启发式追问词库中挑选一条未重复的追问
     *
     * @param kind          灵感类型
     * @param maturity      当前成熟度
     * @param existingNotes 已有记录
     * @return 启发式追问
     */
    private String pickFallbackNudge(String kind, String maturity, List<IdeaNoteDTO> existingNotes) {
        Map<String, List<String>> byMaturity = FALLBACK_NUDGES.getOrDefault(kind, FALLBACK_NUDGES.get("plot"));
        List<String> pool = byMaturity.getOrDefault(maturity, byMaturity.get("seed"));
        Set<String> asked = new LinkedHashSet<>();
        for (IdeaNoteDTO note : existingNotes) {
            if ("ai_prompt".equals(note.getRole()) && StringUtils.hasText(note.getContent())) {
                asked.add(note.getContent());
            }
        }
        for (String candidate : pool) {
            if (!asked.contains(candidate)) {
                return candidate;
            }
        }
        return pool.get(existingNotes.size() % pool.size());
    }

    /**
     * 校验灵感归属权限并返回实体
     *
     * @param ideaId 灵感主键ID
     * @return 灵感实体
     */
    private ScribeIdea requireOwnedIdea(Long ideaId) {
        Long userId = requireUserId();
        boolean admin = workGuard.isAdmin(userId);
        ScribeIdea idea = ideaId == null ? null : ideaMapper.selectOne(new LambdaQueryWrapper<ScribeIdea>()
                .eq(ScribeIdea::getId, ideaId)
                .eq(!admin, ScribeIdea::getUserId, userId));
        if (idea == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "灵感条目不存在");
        }
        return idea;
    }

    /**
     * 获取当前登录/API Key 用户 ID
     *
     * @return 用户ID
     */
    private Long requireUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BizException(HttpStatus.UNAUTHORIZED, "未获取到当前用户");
        }
        return userId;
    }

    /**
     * 批量回查灵感关联作品标题，避免循环查询数据库
     *
     * @param rows 灵感实体列表
     * @return workId 到作品标题的映射
     */
    private Map<Long, String> loadWorkTitles(List<ScribeIdea> rows) {
        List<Long> workIds = rows.stream()
                .map(ScribeIdea::getWorkId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (workIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<ScribeWork> works = workMapper.selectList(new LambdaQueryWrapper<ScribeWork>()
                .select(ScribeWork::getId, ScribeWork::getTitle)
                .in(ScribeWork::getId, workIds));
        Map<Long, String> map = new HashMap<>(works.size());
        for (ScribeWork work : works) {
            map.put(work.getId(), work.getTitle());
        }
        return map;
    }

    /**
     * 回查单部作品标题
     *
     * @param workId 作品ID
     * @return 作品标题或 null
     */
    private String loadSingleWorkTitle(Long workId) {
        if (workId == null) {
            return null;
        }
        ScribeWork work = workMapper.selectOne(new LambdaQueryWrapper<ScribeWork>()
                .select(ScribeWork::getId, ScribeWork::getTitle)
                .eq(ScribeWork::getId, workId));
        return work != null ? work.getTitle() : null;
    }

    /**
     * 转换为响应视图
     *
     * @param entity    灵感实体
     * @param workTitle 作品标题
     * @return 灵感视图对象
     */
    private IdeaVO toVO(ScribeIdea entity, String workTitle) {
        IdeaVO vo = new IdeaVO();
        vo.setId(entity.getId());
        vo.setWorkId(entity.getWorkId());
        vo.setWorkTitle(workTitle);
        vo.setTitle(entity.getTitle());
        vo.setContent(entity.getContent());
        vo.setKind(entity.getKind());
        vo.setMaturity(entity.getMaturity());
        vo.setStatus(entity.getStatus());
        vo.setTags(JsonLists.read(entity.getTags()));
        vo.setPinned(Boolean.TRUE.equals(entity.getPinned()));
        vo.setNotes(JsonLists.readObjects(entity.getNotes(), NOTE_LIST_TYPE));
        vo.setPromotions(JsonLists.readObjects(entity.getPromotions(), PROMOTION_LIST_TYPE));
        vo.setMergedFromIds(JsonLists.readLongs(entity.getMergedFromIds()));
        vo.setCreateTime(entity.getCreateTime());
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }

    /**
     * 判断灵感视图是否命中关键词搜索
     *
     * @param vo 灵感视图
     * @param kw 小写关键词
     * @return true 表示命中
     */
    private boolean matchesKeyword(IdeaVO vo, String kw) {
        if (containsIgnoreCase(vo.getTitle(), kw)
                || containsIgnoreCase(vo.getContent(), kw)
                || containsIgnoreCase(vo.getWorkTitle(), kw)) {
            return true;
        }
        if (vo.getTags() != null && vo.getTags().stream().anyMatch(t -> containsIgnoreCase(t, kw))) {
            return true;
        }
        return vo.getNotes() != null && vo.getNotes().stream().anyMatch(n -> containsIgnoreCase(n.getContent(), kw));
    }

    /**
     * 忽略大小写子串匹配
     *
     * @param text 文本
     * @param kw   小写关键词
     * @return true 表示包含
     */
    private boolean containsIgnoreCase(String text, String kw) {
        return text != null && text.toLowerCase().contains(kw);
    }

    /**
     * 清洗标签（去除前导 # 号与空白）
     *
     * @param tags 原始标签列表
     * @return 清洗后的标签列表
     */
    private List<String> cleanTags(List<String> tags) {
        if (tags == null) {
            return Collections.emptyList();
        }
        return tags.stream()
                .filter(Objects::nonNull)
                .map(s -> s.trim().replaceFirst("^#+", "").trim())
                .filter(s -> !s.isEmpty())
                .distinct()
                .toList();
    }

    /**
     * 校验非空必填文本并去首尾空白
     *
     * @param text    原始文本
     * @param message 错误提示
     * @return 去空白后的文本
     */
    private String trimRequired(String text, String message) {
        if (!StringUtils.hasText(text)) {
            throw new BizException(HttpStatus.BAD_REQUEST, message);
        }
        return text.trim();
    }

    /**
     * 去除首尾空白，空串转 null
     *
     * @param text 原始文本
     * @return 清洗结果或 null
     */
    private String trimToNull(String text) {
        return StringUtils.hasText(text) ? text.trim() : null;
    }

    /**
     * 生成短唯一标识（用于 JSON 子项）
     *
     * @param prefix 前缀
     * @return 唯一标识字符串
     */
    private String newShortId(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    /**
     * 构建内置启发式追问词库
     *
     * @return 按类型与成熟度索引的追问词库
     */
    private static Map<String, Map<String, List<String>>> buildFallbackNudges() {
        Map<String, Map<String, List<String>>> bank = new HashMap<>();

        bank.put("premise", Map.of(
                "seed", List.of(
                        "这个点子里，主角最迫切想得到什么？如果失败了，他会失去什么不可挽回的东西？",
                        "是什么具体事件打破了主角原本平静的生活，逼得他不得不在第一章就迈出第一步？"),
                "clue", List.of(
                        "谁（或什么规则）是阻碍主角达成目标的最大阻力？这个阻力站在自己角度看有没有完全合理的理由？",
                        "如果把前 3 章压缩成一场“不得不联手/不得不逃离”的危机，开篇第一幕会发生在哪里？"),
                "scene", List.of("这个构思已经很完整了！试着用一句话写出「暂定书名 + 主角结局的变化」，就能直接转正建书。"),
                "ready", List.of("已经达到可写状态——要直接「创建新作品」把主角和一句话核心落盘吗？")
        ));

        bank.put("plot", Map.of(
                "seed", List.of(
                        "这个念头发生在什么时间、什么具体空间里？谁是第一个撞见这件事的人？",
                        "如果这件事按常理发展会很平淡，加一个什么「意料之外的小阻碍」能让局面立刻紧张起来？"),
                "clue", List.of(
                        "角色在这场危机里做了什么选择？这个选择有没有埋下后面更大的麻烦？",
                        "如果把这一段改成“双方各怀鬼胎的对话”而不是旁白交代，第一句台词会是什么？"),
                "scene", List.of("这一场戏结束时，留给读者的「章末钩子」或情绪落点是什么？确认后就可以建为大纲章。"),
                "ready", List.of("画面和张力都到位了，直接把它「建为大纲章」或「记为伏笔」吧？")
        ));

        bank.put("character", Map.of(
                "seed", List.of(
                        "这个人物对外展现的样子，和私底下最不愿被人看见的软肋之间，最大的反差是什么？",
                        "如果让他陷入两难——救自己珍视的人，还是守住自己的底线——他会怎么选？"),
                "clue", List.of(
                        "给他设计一个小动作、口头禅或随身物件，让读者不用看名字也能立刻认出是他。",
                        "他和主角第一次见面时，是互相试探、互相利用，还是直接结了梁子？"),
                "scene", List.of("这个人物已经立住了！他在故事中后期会有怎样的成长或反转弧光？"),
                "ready", List.of("人物档案已足够丰满，可以直接「存入设定库」供写作台自动识别引用。")
        ));

        bank.put("dialogue", Map.of(
                "seed", List.of(
                        "这句台词是谁对谁说的？说话时现场气氛是剑拔弩张、强装镇定，还是临别前的克制？",
                        "听完这句话的人，心里真实想法是什么？他嘴上又会怎么顶回去？"),
                "clue", List.of("这句台词背后的潜台词是什么？它能不能悄悄呼应前面的某个伏笔？"),
                "scene", List.of("把这句话放在哪一章的情绪最高点最炸裂？补充一下上下文即可直接入章。"),
                "ready", List.of("金句已带完整语境，写作时可以直接复制进正文或存为大纲章。")
        ));

        bank.put("world", Map.of(
                "seed", List.of(
                        "这条世界观规则会给普通人的日常生活带来什么具体不便或奇特习俗？",
                        "既然有这条规则，那「打破它的人」会付出什么代价？主角会不会正是那个例外？"),
                "clue", List.of("不要用旁白解释这条设定——主角第一次亲眼见识到它生效，是通过哪一件小事？"),
                "scene", List.of("这条设定已经能直接服务剧情，要不要顺手存入设定库并设为 AI 默认上下文？"),
                "ready", List.of("设定已清晰具体，点击「存入设定库」即可锁定规则防吃书。")
        ));

        bank.put("memo", Map.of(
                "seed", List.of("这条备忘对应的是哪一段剧情或哪一个写作习惯？写一条可执行的小动作让它真正落地。"),
                "clue", List.of("把它和当前正在酝酿的一个场景挂钩，下次开写前看一眼就能直接用上。"),
                "scene", List.of("思路已经很清晰了，要不要把它关联到具体作品，避免开写时忘记？"),
                "ready", List.of("这条经验已经非常明确，可以随时置顶提醒自己。")
        ));

        return bank;
    }
}

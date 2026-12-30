package com.nebula.commerce.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.nebula.commerce.dto.ApplyFormulaRequest;
import com.nebula.commerce.entity.EcomFormulaTemplate;
import com.nebula.commerce.entity.EcomProduct;
import com.nebula.commerce.entity.EcomProject;
import com.nebula.commerce.entity.EcomScene;
import com.nebula.commerce.entity.EcomShotTake;
import com.nebula.commerce.entity.EcomStoryboardShot;
import com.nebula.commerce.entity.EcomTalent;
import com.nebula.commerce.mapper.EcomFormulaTemplateMapper;
import com.nebula.commerce.mapper.EcomProductMapper;
import com.nebula.commerce.mapper.EcomProjectMapper;
import com.nebula.commerce.mapper.EcomSceneMapper;
import com.nebula.commerce.mapper.EcomShotTakeMapper;
import com.nebula.commerce.mapper.EcomStoryboardShotMapper;
import com.nebula.commerce.mapper.EcomTalentMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 电商分镜拆镜与 Take 池管理服务
 */
@Service
@RequiredArgsConstructor
public class EcomStoryboardService {

    private final EcomProjectMapper projectMapper;
    private final EcomProductMapper productMapper;
    private final EcomTalentMapper talentMapper;
    private final EcomSceneMapper sceneMapper;
    private final EcomFormulaTemplateMapper formulaMapper;
    private final EcomStoryboardShotMapper shotMapper;
    private final EcomShotTakeMapper takeMapper;
    private final JsonMapper jsonMapper;

    public List<EcomStoryboardShot> listShots(Long userId, Long projectId) {
        requireOwnedProject(userId, projectId);
        return shotMapper.selectList(new LambdaQueryWrapper<EcomStoryboardShot>()
                .eq(EcomStoryboardShot::getProjectId, projectId)
                .isNull(EcomStoryboardShot::getVariantId)
                .orderByAsc(EcomStoryboardShot::getSeqNo));
    }

    @Transactional(rollbackFor = Exception.class)
    public List<EcomStoryboardShot> applyFormula(Long userId, Long projectId, ApplyFormulaRequest req) {
        EcomProject project = requireOwnedProject(userId, projectId);
        String formulaCode = StringUtils.hasText(req.getFormulaCode()) ? req.getFormulaCode() : project.getFormulaCode();
        if (!StringUtils.hasText(formulaCode)) {
            formulaCode = "FORMULA_PAS_SEEDING";
        }
        EcomFormulaTemplate formula = formulaMapper.selectOne(new LambdaQueryWrapper<EcomFormulaTemplate>()
                .eq(EcomFormulaTemplate::getCode, formulaCode));
        if (formula == null) {
            throw new IllegalArgumentException("未找到爆款公式模板: " + formulaCode);
        }

        EcomProduct product = productMapper.selectById(project.getProductId());
        EcomTalent talent = req.getTalentId() != null ? talentMapper.selectById(req.getTalentId()) : null;
        EcomScene scene = req.getSceneId() != null ? sceneMapper.selectById(req.getSceneId()) : null;

        if (Boolean.TRUE.equals(req.getOverwrite())) {
            shotMapper.delete(new LambdaQueryWrapper<EcomStoryboardShot>()
                    .eq(EcomStoryboardShot::getProjectId, projectId)
                    .isNull(EcomStoryboardShot::getVariantId));
        }

        List<EcomStoryboardShot> created = new ArrayList<>();
        String productName = product != null ? product.getName() : "核心商品";
        String talentDesc = talent != null ? talent.getName() : "真实感带货达人";
        String sceneDesc = scene != null ? scene.getName() : "自然窗光现代生活场景";

        try {
            JsonNode slots = jsonMapper.readTree(formula.getSlotsJson());
            int index = 1;
            for (JsonNode slot : slots) {
                EcomStoryboardShot shot = new EcomStoryboardShot();
                shot.setProjectId(projectId);
                shot.setSeqNo(slot.path("seqNo").asInt(index++));
                shot.setShotRole(slot.path("shotRole").asText("selling_point"));
                shot.setDurationSec(BigDecimal.valueOf(slot.path("durationSec").asDouble(4.0)));
                shot.setShotSize(slot.path("shotSize").asText("medium_close"));
                shot.setCameraAngle(slot.path("cameraAngle").asText("eye"));
                shot.setCameraMove(slot.path("cameraMove").asText("push_in"));

                boolean needProduct = slot.path("needProduct").asBoolean(true);
                boolean needTalent = slot.path("needTalent").asBoolean(false);
                if (needProduct && product != null) {
                    shot.setProductAssetId(product.getPrimaryAssetId());
                }
                if (needTalent && talent != null) {
                    shot.setTalentId(talent.getId());
                }
                if (scene != null) {
                    shot.setSceneId(scene.getId());
                }

                String title = slot.path("title").asText("带货分镜");
                String guidance = slot.path("guidance").asText("");
                shot.setOnScreenText(title);
                shot.setVisualAction(guidance);
                shot.setVoiceoverText(buildDraftVoiceover(shot.getShotRole(), productName, product != null ? product.getPriceOffer() : null));
                shot.setImagePrompt(buildDraftImagePrompt(project.getAspectRatio(), shot.getShotSize(), shot.getCameraAngle(),
                        productName, needProduct, talentDesc, needTalent, sceneDesc, guidance));
                shot.setVideoPrompt(buildDraftVideoPrompt(shot.getDurationSec(), shot.getCameraMove(), productName, needProduct, needTalent));
                shot.setQcStatus("pending");

                shotMapper.insert(shot);
                created.add(shot);
            }
        } catch (Exception e) {
            throw new IllegalStateException("解析爆款公式槽位失败: " + e.getMessage(), e);
        }

        project.setFormulaTemplateId(formula.getId());
        project.setFormulaCode(formula.getCode());
        project.setTargetDurationSec(formula.getTargetDurationSec());
        project.setStage("script_ready");
        projectMapper.updateById(project);

        formula.setUsageCount((formula.getUsageCount() == null ? 0 : formula.getUsageCount()) + 1);
        formulaMapper.updateById(formula);

        return created;
    }

    @Transactional(rollbackFor = Exception.class)
    public List<EcomStoryboardShot> saveShots(Long userId, Long projectId, List<EcomStoryboardShot> shots) {
        requireOwnedProject(userId, projectId);
        List<EcomStoryboardShot> saved = new ArrayList<>();
        int seq = 1;
        for (EcomStoryboardShot item : shots) {
            item.setProjectId(projectId);
            if (item.getSeqNo() == null) {
                item.setSeqNo(seq);
            }
            seq++;
            if (item.getId() != null) {
                shotMapper.updateById(item);
            } else {
                if (!StringUtils.hasText(item.getQcStatus())) {
                    item.setQcStatus("pending");
                }
                shotMapper.insert(item);
            }
            saved.add(item);
        }
        return saved;
    }

    public List<EcomShotTake> listTakes(Long userId, Long projectId, Long shotId) {
        requireOwnedProject(userId, projectId);
        return takeMapper.selectList(new LambdaQueryWrapper<EcomShotTake>()
                .eq(EcomShotTake::getProjectId, projectId)
                .eq(EcomShotTake::getShotId, shotId)
                .orderByDesc(EcomShotTake::getId));
    }

    @Transactional(rollbackFor = Exception.class)
    public EcomShotTake addTake(Long userId, Long projectId, Long shotId, EcomShotTake take) {
        requireOwnedProject(userId, projectId);
        EcomStoryboardShot shot = shotMapper.selectById(shotId);
        if (shot == null || !projectId.equals(shot.getProjectId())) {
            throw new IllegalArgumentException("分镜不存在");
        }
        take.setId(null);
        take.setProjectId(projectId);
        take.setShotId(shotId);
        if (!StringUtils.hasText(take.getTakeType())) {
            take.setTakeType(StringUtils.hasText(take.getVideoUrl()) ? "video" : "keyframe");
        }
        if (!StringUtils.hasText(take.getStatus())) {
            take.setStatus("ready");
        }
        if (take.getIsSelected() == null) {
            take.setIsSelected(0);
        }
        takeMapper.insert(take);

        if (Integer.valueOf(1).equals(take.getIsSelected())) {
            selectTake(userId, projectId, shotId, take.getId());
        }
        return take;
    }

    @Transactional(rollbackFor = Exception.class)
    public EcomStoryboardShot selectTake(Long userId, Long projectId, Long shotId, Long takeId) {
        requireOwnedProject(userId, projectId);
        EcomStoryboardShot shot = shotMapper.selectById(shotId);
        EcomShotTake take = takeMapper.selectById(takeId);
        if (shot == null || take == null || !projectId.equals(shot.getProjectId()) || !shotId.equals(take.getShotId())) {
            throw new IllegalArgumentException("分镜或 Take 不存在");
        }

        takeMapper.update(null, new LambdaUpdateWrapper<EcomShotTake>()
                .eq(EcomShotTake::getShotId, shotId)
                .eq(EcomShotTake::getTakeType, take.getTakeType())
                .set(EcomShotTake::getIsSelected, 0));

        take.setIsSelected(1);
        takeMapper.updateById(take);

        shot.setSelectedTakeId(take.getId());
        if (StringUtils.hasText(take.getImageUrl())) {
            shot.setSelectedImageUrl(take.getImageUrl());
        }
        if (StringUtils.hasText(take.getVideoUrl())) {
            shot.setSelectedVideoUrl(take.getVideoUrl());
            shot.setQcStatus("video_ready");
        } else {
            shot.setQcStatus("keyframe_ready");
        }
        shotMapper.updateById(shot);
        return shot;
    }

    private EcomProject requireOwnedProject(Long userId, Long projectId) {
        EcomProject project = projectMapper.selectOne(new LambdaQueryWrapper<EcomProject>()
                .eq(EcomProject::getId, projectId)
                .eq(EcomProject::getUserId, userId));
        if (project == null) {
            throw new IllegalArgumentException("带货项目不存在或无权访问");
        }
        return project;
    }

    private String buildDraftVoiceover(String role, String productName, String priceOffer) {
        return switch (role) {
            case "hook" -> "还在为日常痛点发愁？看看这个实测表现！";
            case "pain" -> "之前试过不少普通款式，用起来总是差点意思。";
            case "reveal" -> "直到换了这款" + productName + "，体验真的省心不少。";
            case "selling_point" -> "近看它的材质与细节做工，质感相当扎实。";
            case "proof" -> "现场实测一下效果，前后对比一眼就能看出来。";
            case "lifestyle" -> "平时居家或者出门随手一拿，高频使用很顺手。";
            case "cta" -> StringUtils.hasText(priceOffer)
                    ? "现在入手" + priceOffer + "，点击左下角小黄车看看！"
                    : "现在下单有限时福利机制，点击左下角小黄车了解详情！";
            default -> "一起来看看" + productName + "的真实使用体验。";
        };
    }

    private String buildDraftImagePrompt(String aspectRatio, String shotSize, String cameraAngle,
                                         String productName, boolean needProduct,
                                         String talentDesc, boolean needTalent,
                                         String sceneDesc, String guidance) {
        StringBuilder sb = new StringBuilder();
        sb.append("画幅 ").append(StringUtils.hasText(aspectRatio) ? aspectRatio : "9:16")
                .append("，高端商业电商带货短视频首帧，单幅完整画面，无字幕、无水印、无价格贴纸。\n")
                .append("镜头与安全区：").append(shotSize).append("，").append(cameraAngle)
                .append("，主体居中略偏上，避开底部22%购物车区与右侧15%互动按钮区。\n");
        if (needProduct) {
            sb.append("商品绝对锁形：严格还原参考图中「").append(productName)
                    .append("」的外形比例、颜色、材质与包装Logo，禁止变形或文字乱码。\n");
        }
        if (needTalent) {
            sb.append("达人表演：").append(talentDesc).append("，自然真实微表情，手部五指解剖自然贴合无穿模。\n");
        }
        sb.append("场景与画面焦点：").append(sceneDesc).append("，").append(guidance);
        return sb.toString();
    }

    private String buildDraftVideoPrompt(BigDecimal durationSec, String cameraMove,
                                         String productName, boolean needProduct, boolean needTalent) {
        String dur = durationSec != null ? durationSec.stripTrailingZeros().toPlainString() : "4";
        if (needTalent) {
            return "严格基于首帧稳态延续，单镜时长 " + dur + " 秒。达人自然口播与真诚微表情，手持「" + productName
                    + "」保持稳态微调（严禁大甩手或翻面遮挡Logo），" + cameraMove
                    + "，保持五官、五指与商品包装全程清晰不变形。";
        }
        if (needProduct) {
            return "严格基于首帧商品画面自然延续运动，单镜时长 " + dur + " 秒。「" + productName
                    + "」外形、颜色与Logo全程绝对锁死不变形，展现细腻材质高光与物理微动态，单一稳态运镜："
                    + cameraMove + "，24fps 商业广告质感，无闪烁跳切。";
        }
        return "严格基于首帧自然延续，单镜时长 " + dur + " 秒，展现清晰单一物理动作与自然光影反馈，单一运镜："
                + cameraMove + "，画面稳定无闪烁。";
    }
}

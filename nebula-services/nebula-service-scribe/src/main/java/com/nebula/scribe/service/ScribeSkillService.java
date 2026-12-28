package com.nebula.scribe.service;

import com.nebula.scribe.dto.ScribeSkillSaveRequest;
import com.nebula.scribe.vo.ScribeSkillVO;

import java.util.List;
import java.util.Map;

/**
 * 写作台制片技能服务接口（对接平台共享表 {@code ai_skill}）
 * 1. 与 {@code nebula-service-manager} 后台技能管理共享 {@code ai_skill}，合并数据库记录与 5 套短剧制片内置兜底技能
 * 2. 提供检索、编辑保存（限定 {@code SCRIBE_*} 前缀）、启停切换及标准 {@code SKILL.md} 导出能力
 *
 * @date: 2026-12-28 12:04:00
 * @author xiangqian
 */
public interface ScribeSkillService {

    /**
     * 查询写作台可用技能列表与概览统计
     *
     * @param keyword     可选关键词（匹配编码、名称、描述、备注或正文）
     * @param status      可选状态过滤（0/1，为空不过滤）
     * @param triggerType 可选触发方式过滤（AUTO/MANUAL，为空不过滤）
     * @param includeAll  是否连同平台其它非 {@code SCRIBE_*} 启用技能一并只读展示
     * @return 含 {@code items} 与 {@code stats} 的聚合映射
     */
    Map<String, Object> listSkills(String keyword, Integer status, String triggerType, boolean includeAll);

    /**
     * 列出全部处于启用状态的短剧制片技能（供 MCP {@code scribe://skills} 资源使用）
     *
     * @return 已启用技能列表
     */
    List<ScribeSkillVO> listEnabledScribeSkills();

    /**
     * 按技能编码或短目录名查询单条技能详情
     *
     * @param skillCodeOrSlug 技能编码（如 {@code SCRIBE_DRAMA_PIPELINE}）或短目录名（如 {@code scribe-drama-pipeline}）
     * @return 技能详情视图
     */
    ScribeSkillVO detail(String skillCodeOrSlug);

    /**
     * 新建或更新 {@code SCRIBE_*} 技能至平台共享表 {@code ai_skill}
     *
     * @param req 保存请求体
     * @return 保存后的技能视图
     */
    ScribeSkillVO save(ScribeSkillSaveRequest req);

    /**
     * 切换指定 {@code SCRIBE_*} 技能的启用/停用状态
     *
     * @param skillCode 技能编码
     * @param status    目标状态（1=启用，0=停用）
     * @return 更新后的技能视图
     */
    ScribeSkillVO toggleStatus(String skillCode, Integer status);

    /**
     * 删除共享表 {@code ai_skill} 中指定的 {@code SCRIBE_*} 技能
     *
     * @param skillCode 技能编码或短目录名（必须属于 {@code SCRIBE_*} 前缀）
     * @return 删除结果摘要（含是否回退为内置基线标记）
     */
    Map<String, Object> delete(String skillCode);

    /**
     * 导出符合 Agent Skills 规范（YAML frontmatter + Markdown 正文）的 {@code SKILL.md} 文本
     *
     * @param skillCodeOrSlug 技能编码或短目录名
     * @return 完整 {@code SKILL.md} 字符串
     */
    String exportSkillMd(String skillCodeOrSlug);
}

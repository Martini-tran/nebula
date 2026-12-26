package com.nebula.scribe.dto;

import lombok.Data;

/**
 * 镜头角色与定妆造型组绑定条目
 * 1. 指定单个镜头中出场的人物设定条目ID
 * 2. 可选精确指定该角色在当前镜头采用的定妆造型图集组ID
 *
 * @date: 2026-12-26 17:35:00
 * @author xiangqian
 */
@Data
public class ShotCharacterBindingDTO {

    /**
     * 角色设定条目ID（关联 scribe_lore_entry.id）
     */
    private Long characterId;

    /**
     * 可选定妆图集组ID（关联 scribe_casting_group.id，字符串序列化形式）
     */
    private String groupId;
}

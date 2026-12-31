package com.nebula.scribe.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.nebula.scribe.util.PgJsonbStringTypeHandler;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 3D 模型资产主表实体（对应 {@code scribe_model_asset}）
 */
@Data
@TableName(value = "scribe_model_asset", autoResultMap = true)
public class ScribeModelAsset implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String name;

    private String categoryCode;

    @TableField(typeHandler = PgJsonbStringTypeHandler.class)
    private String facets;

    @TableField(typeHandler = PgJsonbStringTypeHandler.class)
    private String tags;

    private String description;

    private String source;

    private String coverUrl;

    private String previewGlbUrl;

    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    @TableLogic(value = "0", delval = "1")
    private Integer deleted;

    private LocalDateTime deleteTime;
}

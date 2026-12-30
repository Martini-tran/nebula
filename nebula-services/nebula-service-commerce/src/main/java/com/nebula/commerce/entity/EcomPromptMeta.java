package com.nebula.commerce.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@TableName("ecom_prompt_meta")
public class EcomPromptMeta implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private String promptCode;
    private String stage;
    private String category;
    private String style;
    private String modelFamily;
    private String scope;
    private Long ownerUserId;
    private String tags;
    private String negativePrompt;
    private String status;
    private Integer activeVersion;
    private Integer adoptedCount;
    private Integer rejectedCount;
    private Integer refineCount;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}

package com.nebula.commerce.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("ecom_storyboard_shot")
public class EcomStoryboardShot implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long projectId;
    private Long variantId;
    private Integer seqNo;
    private String shotRole;
    private BigDecimal durationSec;
    private String shotSize;
    private String cameraAngle;
    private String cameraMove;
    private Long productAssetId;
    private Long talentId;
    private Long sceneId;
    private String voiceoverText;
    private String onScreenText;
    private String visualAction;
    private String imagePrompt;
    private String videoPrompt;
    private Long selectedTakeId;
    private String selectedImageUrl;
    private String selectedVideoUrl;
    private String qcStatus;
    private String complianceFlagsJson;

    @TableLogic
    private Integer deleted;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}

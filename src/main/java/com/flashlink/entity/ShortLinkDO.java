package com.flashlink.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_link")
public class ShortLinkDO {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String shortCode;
    private String originUrl;
    private String domain;
    private String gid;
    private Integer validType;
    private LocalDateTime validDate;
    private Integer enableStatus;
    private Long totalPv;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    @TableLogic
    private Integer delFlag;
}

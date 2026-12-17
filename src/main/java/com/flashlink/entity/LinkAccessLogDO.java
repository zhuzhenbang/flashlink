package com.flashlink.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_link_access_log")
public class LinkAccessLogDO {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String shortCode;
    private String msgId;
    private String ip;
    private String os;
    private String browser;
    private String device;
    private LocalDateTime accessTime;
    private LocalDateTime createTime;
}

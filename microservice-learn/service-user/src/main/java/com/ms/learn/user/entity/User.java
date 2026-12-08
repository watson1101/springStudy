package com.ms.learn.user.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 用户实体（对应表 ms_ds_user.t_user）
 */
@Data
@TableName("t_user")
public class User implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private String username;

    @JsonIgnore
    private String passwordHash;

    private String nickname;

    private String email;

    /** 员工号（唯一，可空；对应需求 F-111-01） */
    private String employeeNo;

    /** 联系电话 */
    private String phone;

    /** 地址 */
    private String address;

    private Boolean enabled;

    private LocalDateTime createTime;
}

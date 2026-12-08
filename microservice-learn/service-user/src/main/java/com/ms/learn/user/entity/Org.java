package com.ms.learn.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 组织实体（对应表 ms_ds_user.t_org）。
 *
 * <p>组织架构是一棵任意层级的树，通过 {@code parentId} 指向父组织：
 * <ul>
 *   <li>{@code parentId = 0} 表示根组织（如"总公司"）；</li>
 *   <li>子组织的 parentId 指向父组织 id，理论上层级深度无限制。</li>
 * </ul>
 *
 * <p><b>关键设计</b>：{@code type} 字段是自由字符串（如"公司"/"分公司"/"部门"/"小组"），
 * 由业务数据决定，代码中不使用枚举写死——这样管理员可以创建任意类型的组织层级，
 * 符合需求 F-110-01「分公司和部门只是组织架构中的一个层级，不要写死」。</p>
 *
 * <p>与 {@link User} 的关系：多对多。一个用户可属于多个组织（{@code t_user_org} 关联表），
 * 一个组织也可包含多个用户，不区分主组织。</p>
 */
@Data
@TableName("t_org")
public class Org implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 主键，数据库自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 组织名称，如"研发部" */
    private String name;

    /** 组织类型（自由字符串，不写死枚举），如"公司"/"分公司"/"部门" */
    private String type;

    /** 父组织 ID；0 表示根组织 */
    private Long parentId;

    /** 同级排序号，升序排列 */
    private Integer sortOrder;

    /** 是否启用：true=启用，false=停用 */
    private Boolean enabled;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;
}

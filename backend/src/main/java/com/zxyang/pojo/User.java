package com.zxyang.pojo;

import java.time.LocalDateTime;
import lombok.Data;

/**
 * 系统用户实体
 *
 * 对应数据库中的 user 表
 */
@Data
public class User {

    private Integer id;

    /** 登录用户名 */
    private String username;

    /** 登录密码 */
    private String password;

    /** 头像地址 */
    private String avatar;

    /** 性别 */
    private String gender;

    /** 最近一次模型刷新时间 */
    private LocalDateTime lastModelRefreshTime;

    /** 注册时间 */
    private LocalDateTime registerTime;
}

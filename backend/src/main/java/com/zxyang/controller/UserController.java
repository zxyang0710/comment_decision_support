package com.zxyang.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.zxyang.mapper.UserMapper;
import com.zxyang.pojo.Result;
import com.zxyang.pojo.User;

import lombok.Data;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestController
@RequestMapping("/user")
public class UserController {

    @Autowired
    private UserMapper userMapper;

    @GetMapping("/profile")
    public Result profile(@RequestParam("userId") Integer userId) {
        if (userId == null) {
            return Result.error("userId 不能为空");
        }
        User user = userMapper.getById(userId);
        if (user == null) {
            return Result.error("用户不存在");
        }
        user.setPassword(null);
        return Result.success(user);
    }

    @PutMapping("/profile")
    public Result updateProfile(@RequestBody UpdateProfileDTO dto) {
        if (dto.getUserId() == null) {
            return Result.error("用户ID不能为空");
        }

        // 校验用户名唯一性
        if (dto.getUsername() != null && !dto.getUsername().trim().isEmpty()) {
            User existingUser = userMapper.getByUsername(dto.getUsername().trim());
            if (existingUser != null && !existingUser.getId().equals(dto.getUserId())) {
                return Result.error("用户名已存在，请换一个");
            }
        }

        User user = new User();
        user.setId(dto.getUserId());
        user.setUsername(dto.getUsername());
        user.setAvatar(dto.getAvatar());
        user.setGender(dto.getGender());
        userMapper.update(user);
        return Result.success("更新成功");
    }

    @PostMapping("/password")
    public Result updatePassword(@RequestBody UpdatePasswordDTO dto) {
        if (dto.getUserId() == null) {
            return Result.error("userId 不能为空");
        }
        if (dto.getOldPassword() == null || dto.getOldPassword().isEmpty()) {
            return Result.error("旧密码不能为空");
        }
        if (dto.getNewPassword() == null || dto.getNewPassword().isEmpty()) {
            return Result.error("新密码不能为空");
        }

        User dbUser = userMapper.getById(dto.getUserId());
        if (dbUser == null) {
            return Result.error("用户不存在");
        }
        if (dbUser.getPassword() == null || !dbUser.getPassword().equals(dto.getOldPassword())) {
            return Result.error("旧密码不正确");
        }

        User user = new User();
        user.setId(dto.getUserId());
        user.setPassword(dto.getNewPassword());
        userMapper.update(user);
        return Result.success("密码修改成功");
    }

    @Data
    public static class UpdateProfileDTO {
        private Integer userId;
        private String username;
        private String avatar;
        private String gender;
    }

    @Data
    public static class UpdatePasswordDTO {
        private Integer userId;
        private String oldPassword;
        private String newPassword;
    }
}

package com.zxyang.pojo;

import lombok.Data;

/**
 * Registration request payload.
 */
@Data
public class RegisterDTO {

    /**
     * Username.
     */
    private String username;

    /**
     * Password.
     */
    private String password;
}

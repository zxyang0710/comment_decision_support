package com.zxyang.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class RootRedirectController {

    @GetMapping("/")
    public String redirectToFrontendHome() {
        // Backend root is used as a convenience entry in local development.
        return "redirect:http://localhost:5173/";
    }
}

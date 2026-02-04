package com.techpath.controller;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@CrossOrigin(
    origins = {
        "https://tptechpath.netlify.app",
        "http://localhost:3000"
    },
    allowedHeaders = "*",
    allowCredentials = "true",
    methods = {
        RequestMethod.GET,
        RequestMethod.POST,
        RequestMethod.OPTIONS
    }
)
public class AuthController {

    //@PostMapping("/login")
    //@PostMapping("/register")

    @GetMapping("/status")
    public String getStatus(){
        return "Connection OK!";
    }

}

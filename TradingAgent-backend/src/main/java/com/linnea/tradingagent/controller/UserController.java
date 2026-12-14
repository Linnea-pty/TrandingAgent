package com.linnea.tradingagent.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.linnea.tradingagent.common.ApiResponse;
import com.linnea.tradingagent.common.AuthContext;
import com.linnea.tradingagent.dto.AvatarUpdateRequest;
import com.linnea.tradingagent.dto.ContactUpdateRequest;
import com.linnea.tradingagent.dto.PasswordChangeRequest;
import com.linnea.tradingagent.entity.User;
import com.linnea.tradingagent.service.UserService;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/me")
    public ApiResponse<User> me() {
        return ApiResponse.ok(userService.me(AuthContext.requireUserId()));
    }

    @GetMapping
    public ApiResponse<List<User>> list(@RequestParam(required = false) String keyword) {
        return ApiResponse.ok(userService.list(keyword));
    }

    @GetMapping("/{id}")
    public ApiResponse<User> byId(@PathVariable String id) {
        return ApiResponse.ok(userService.byId(id));
    }

    @PostMapping("/me/verify")
    public ApiResponse<User> verify() {
        return ApiResponse.ok(userService.verifyMe(AuthContext.requireUserId()));
    }

    @PostMapping("/{id}/approve")
    public ApiResponse<User> approve(@PathVariable String id) {
        return ApiResponse.ok(userService.approve(id));
    }

    @PostMapping("/{id}/ban")
    public ApiResponse<User> ban(@PathVariable String id) {
        return ApiResponse.ok(userService.ban(id, true));
    }

    @PostMapping("/{id}/unban")
    public ApiResponse<User> unban(@PathVariable String id) {
        return ApiResponse.ok(userService.ban(id, false));
    }

    @PostMapping("/me/password")
    public ApiResponse<Void> changePassword(@RequestBody PasswordChangeRequest request) {
        userService.changePassword(AuthContext.requireUserId(), request);
        return ApiResponse.ok();
    }

    @PostMapping("/me/contact")
    public ApiResponse<User> updateContact(@RequestBody ContactUpdateRequest request) {
        return ApiResponse.ok(userService.updateContact(AuthContext.requireUserId(), request));
    }

    @PostMapping("/me/avatar")
    public ApiResponse<User> updateAvatar(@RequestBody AvatarUpdateRequest request) {
        return ApiResponse.ok(userService.updateAvatar(AuthContext.requireUserId(), request.objectKey()));
    }
}

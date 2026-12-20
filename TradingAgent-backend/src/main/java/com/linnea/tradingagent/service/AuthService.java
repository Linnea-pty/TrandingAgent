package com.linnea.tradingagent.service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.linnea.tradingagent.common.BizException;
import com.linnea.tradingagent.common.Ids;
import com.linnea.tradingagent.common.TokenService;
import com.linnea.tradingagent.config.AppProperties;
import com.linnea.tradingagent.dto.LoginRequest;
import com.linnea.tradingagent.entity.User;
import com.linnea.tradingagent.mapper.UserMapper;

@Service
public class AuthService {

    private final UserMapper userMapper;
    private final TokenService tokenService;
    private final AppProperties properties;

    public AuthService(UserMapper userMapper, TokenService tokenService, AppProperties properties) {
        this.userMapper = userMapper;
        this.tokenService = tokenService;
        this.properties = properties;
    }

    public Map<String, Object> login(LoginRequest request) {
        String account = request == null || request.account() == null ? "" : request.account().trim();
        if (account.isBlank()) {
            // 校园统一身份认证入口：未填写账号时使用演示账号
            User demo = userMapper.selectById(properties.getDemoUserId());
            if (demo == null) {
                throw BizException.notFound("演示账号未初始化");
            }
            if (Boolean.TRUE.equals(demo.getBanned())) {
                throw BizException.forbidden("该账号已被封禁");
            }
            return payload(demo);
        }
        User user = userMapper.selectOne(Wrappers.<User>lambdaQuery()
                .eq(User::getAccount, account)
                .or()
                .eq(User::getPhone, account)
                .last("limit 1"));
        if (user == null) {
            throw BizException.badRequest("账号或密码不正确");
        }
        if (Boolean.TRUE.equals(user.getBanned())) {
            throw BizException.forbidden("该账号已被封禁");
        }
        String stored = user.getPassword();
        String input = request.password() == null ? "" : request.password();
        if (stored == null || stored.isBlank() || !stored.equals(input)) {
            throw BizException.badRequest("账号或密码不正确");
        }
        return payload(user);
    }

    public Map<String, Object> register(LoginRequest request) {
        String account = request == null || request.account() == null || request.account().isBlank()
                ? "user" + System.currentTimeMillis()
                : request.account().trim();
        Long existing = userMapper.selectCount(Wrappers.<User>lambdaQuery()
                .eq(User::getAccount, account));
        if (existing != null && existing > 0) {
            throw BizException.badRequest("该账号已注册，请直接登录");
        }
        String name = request == null || request.name() == null || request.name().isBlank()
                ? "新同学" : request.name().trim();
        String password = request == null || request.password() == null || request.password().isBlank()
                ? "123456" : request.password();
        User user = new User();
        user.setId(Ids.of("u"));
        user.setAccount(account);
        user.setPassword(password);
        user.setName(name);
        user.setCollege("未填写学院");
        user.setGrade("2026 级");
        user.setCredit(90);
        user.setVerified(false);
        user.setColor("#00A6B8");
        user.setBio("刚刚加入谦价，准备让闲置继续流动。");
        user.setJoined("2026.09");
        user.setSold(0);
        user.setRating(new java.math.BigDecimal("5.0"));
        user.setBanned(false);
        user.setRole("user");
        user.setCreatedAt(LocalDateTime.now());
        userMapper.insert(user);
        return payload(user);
    }

    public Map<String, Object> demo() {
        User user = userMapper.selectById(properties.getDemoUserId());
        if (user == null) {
            throw BizException.notFound("演示账号未初始化");
        }
        if (Boolean.TRUE.equals(user.getBanned())) {
            throw BizException.forbidden("该账号已被封禁");
        }
        return payload(user);
    }

    public void logout(String token) {
        tokenService.revoke(token);
    }

    private Map<String, Object> payload(User user) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("token", tokenService.issue(user.getId()));
        data.put("user", user);
        return data;
    }
}

package com.linnea.tradingagent.common;

public final class AuthContext {

    private static final ThreadLocal<String> USER_ID = new ThreadLocal<>();

    private AuthContext() {
    }

    public static void setUserId(String userId) {
        USER_ID.set(userId);
    }

    public static String getUserId() {
        return USER_ID.get();
    }

    public static String requireUserId() {
        String userId = USER_ID.get();
        if (userId == null || userId.isBlank()) {
            throw BizException.unauthorized();
        }
        return userId;
    }

    public static void clear() {
        USER_ID.remove();
    }
}

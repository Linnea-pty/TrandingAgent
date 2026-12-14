package com.linnea.tradingagent.common;

public final class Ids {

    private Ids() {
    }

    public static String of(String prefix) {
        return prefix + System.currentTimeMillis() + (int) (Math.random() * 900 + 100);
    }

    public static String task() {
        String hex = Long.toHexString(System.nanoTime());
        return "task-" + hex.substring(Math.max(0, hex.length() - 4));
    }
}

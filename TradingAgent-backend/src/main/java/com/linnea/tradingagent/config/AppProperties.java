package com.linnea.tradingagent.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private String demoUserId = "u0";
    private Ai ai = new Ai();
    private Agent agent = new Agent();
    private Storage storage = new Storage();

    public static class Storage {
        private String root = "./uploads";
        private String publicPrefix = "/uploads";
        private int maxSizeMb = 5;
        private int videoMaxSizeMb = 50;
        private int maxDimension = 1600;

        public String getRoot() {
            return root;
        }

        public void setRoot(String root) {
            this.root = root;
        }

        public String getPublicPrefix() {
            return publicPrefix;
        }

        public void setPublicPrefix(String publicPrefix) {
            this.publicPrefix = publicPrefix;
        }

        public int getMaxSizeMb() {
            return maxSizeMb;
        }

        public void setMaxSizeMb(int maxSizeMb) {
            this.maxSizeMb = maxSizeMb;
        }

        public int getMaxDimension() {
            return maxDimension;
        }

        public void setMaxDimension(int maxDimension) {
            this.maxDimension = maxDimension;
        }

        public int getVideoMaxSizeMb() {
            return videoMaxSizeMb;
        }

        public void setVideoMaxSizeMb(int videoMaxSizeMb) {
            this.videoMaxSizeMb = videoMaxSizeMb;
        }
    }

    public static class Ai {
        private String apiKey = "";
        private String baseUrl = "https://api.openai.com/v1";
        private String model = "gpt-4o-mini";
        private int timeoutSeconds = 30;

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getModel() {
            return model;
        }

        public void setModel(String model) {
            this.model = model;
        }

        public int getTimeoutSeconds() {
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(int timeoutSeconds) {
            this.timeoutSeconds = timeoutSeconds;
        }
    }

    public static class Agent {
        private long roundIntervalMs = 3000;
        private int maxRounds = 8;

        public long getRoundIntervalMs() {
            return roundIntervalMs;
        }

        public void setRoundIntervalMs(long roundIntervalMs) {
            this.roundIntervalMs = roundIntervalMs;
        }

        public int getMaxRounds() {
            return maxRounds;
        }

        public void setMaxRounds(int maxRounds) {
            this.maxRounds = maxRounds;
        }
    }

    public String getDemoUserId() {
        return demoUserId;
    }

    public void setDemoUserId(String demoUserId) {
        this.demoUserId = demoUserId;
    }

    public Ai getAi() {
        return ai;
    }

    public void setAi(Ai ai) {
        this.ai = ai;
    }

    public Agent getAgent() {
        return agent;
    }

    public void setAgent(Agent agent) {
        this.agent = agent;
    }

    public Storage getStorage() {
        return storage;
    }

    public void setStorage(Storage storage) {
        this.storage = storage;
    }
}

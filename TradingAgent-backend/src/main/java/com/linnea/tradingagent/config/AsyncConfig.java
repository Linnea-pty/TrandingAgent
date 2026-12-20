package com.linnea.tradingagent.config;

import java.util.concurrent.Executor;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** 监控 Agent 的异步观察线程池：不阻塞发布 / 议价 / 下单主链路 */
@Configuration
@EnableAsync
public class AsyncConfig {

    @Bean(name = "monitorExecutor")
    public Executor monitorExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("monitor-agent-");
        executor.setDaemon(true);
        executor.initialize();
        return executor;
    }

    /** 画像 Agent 的异步推理线程池：行为事件触发后合并刷新，不阻塞浏览 / 收藏 / 评论主链路 */
    @Bean(name = "profileExecutor")
    public Executor profileExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("profile-agent-");
        executor.setDaemon(true);
        executor.initialize();
        return executor;
    }
}

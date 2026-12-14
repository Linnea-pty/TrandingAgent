package com.linnea.tradingagent;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

import com.linnea.tradingagent.config.AppProperties;

@SpringBootApplication
@EnableScheduling
@MapperScan("com.linnea.tradingagent.mapper")
@EnableConfigurationProperties(AppProperties.class)
public class TradingAgentApplication {

    public static void main(String[] args) {
        SpringApplication.run(TradingAgentApplication.class, args);
    }
}

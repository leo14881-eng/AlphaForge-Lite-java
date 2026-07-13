package com.alphaforge.execution;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * AlphaForge-Lite 交易执行服务启动类。
 * 与 Python 策略大脑通过 REST 信号接口对接，承担多租户 SaaS 场景下的模拟盘/实盘双模交易执行、
 * 资产对账与收益审计职责。
 */
@SpringBootApplication
@MapperScan("com.alphaforge.execution.mapper")
public class ExecutionServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ExecutionServiceApplication.class, args);
    }
}

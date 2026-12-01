package com.example.rels.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/** 디스코드 알림을 요청 스레드와 분리해서 보내기 위해 @Async를 켠다. */
@Configuration
@EnableAsync
public class AsyncConfig {
}

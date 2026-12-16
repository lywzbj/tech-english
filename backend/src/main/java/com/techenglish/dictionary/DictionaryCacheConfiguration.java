package com.techenglish.dictionary;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 词典缓存异步落库线程池：查询请求返回后，由单线程池按顺序写入主库，
 * 避免并发查词同时写 SQLite 造成锁竞争；队列满时丢弃并记录告警，不阻塞查词。
 */
@Configuration
public class DictionaryCacheConfiguration {

    private static final Logger log = LoggerFactory.getLogger(DictionaryCacheConfiguration.class);

    @Bean(name = "dictionaryCacheExecutor")
    public ThreadPoolTaskExecutor dictionaryCacheExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(500);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("dict-cache-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(5);
        executor.setRejectedExecutionHandler((task, pool) ->
                log.warn("词典缓存异步落库队列已满，丢弃本次写入（active={}，queued={}）。",
                        pool.getActiveCount(), pool.getQueue().size()));
        return executor;
    }
}

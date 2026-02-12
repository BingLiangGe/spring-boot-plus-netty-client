package io.geekidea.boot.jt8082.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 模拟器专用线程池：
 * 1) dbExecutor：专门用于写库（在线/离线/失败等），严禁在 Netty EventLoop 线程里做 JDBC
 *
 * 关键点：
 * - 队列要足够大（连接洪峰时会堆在线事件）
 * - 拒绝策略不要把异常抛回 Netty I/O 线程（否则仍可能引发连锁问题）
 */
@Slf4j
@Configuration
public class SimulatorExecutorConfig {

    @Bean(name = "simDbExecutor")
    public ThreadPoolTaskExecutor simDbExecutor(SimulatorProperties props) {
        ThreadPoolTaskExecutor ex = new ThreadPoolTaskExecutor();

        int core = Math.max(2, props.getDbExecutorCoreSize());
        int max = Math.max(core, props.getDbExecutorMaxSize());
        int queue = Math.max(10_000, props.getDbExecutorQueueCapacity());

        ex.setCorePoolSize(core);
        ex.setMaxPoolSize(max);
        ex.setQueueCapacity(queue);
        ex.setKeepAliveSeconds(60);
        ex.setThreadNamePrefix("sim-db-");

        // ✅ 推荐：队列满了就丢弃“最旧任务”，并打日志计数（不要把压力反向传递到 Netty I/O 线程）
        ex.setRejectedExecutionHandler(new ThreadPoolExecutor.DiscardOldestPolicy());
        ex.initialize();

        log.info("[SIM_EXECUTOR] simDbExecutor ready, core={}, max={}, queue={}", core, max, queue);
        return ex;
    }
}

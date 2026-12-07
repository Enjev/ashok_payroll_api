package com.jeevantech.payroll.config;

import com.jeevantech.payroll.audit.ActorContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.lang.reflect.Method;
import java.util.concurrent.Executor;

/**
 * Async thread-pool configuration.
 *
 * H1 fix: Implements AsyncConfigurer and registers a custom
 * AsyncUncaughtExceptionHandler so exceptions thrown inside @Async void methods
 * (e.g. computeRunAsync) are always logged with full context instead of being
 * silently swallowed by Spring's default handler.
 *
 * Note: computeRunAsync itself now catches all exceptions and sets FAILED status
 * (see PayrollRunService). The handler below is a safety-net for any @Async void
 * method that doesn't have its own try/catch.
 */
@Slf4j
@Configuration
@EnableAsync
public class AsyncConfig implements AsyncConfigurer {

    @Bean(name = "batchTaskExecutor")
    public Executor batchTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(5);
        executor.setMaxPoolSize(20);
        executor.setQueueCapacity(500);
        executor.setThreadNamePrefix("Batch-");
        executor.setTaskDecorator(ActorContext::wrap);
        executor.initialize();
        return executor;
    }

    @Bean(name = "payrollRunExecutor")
    public Executor payrollRunExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(10);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("PR-Run-");
        executor.setTaskDecorator(ActorContext::wrap);
        // AbortPolicy (default): if the queue is full, the invoking thread gets a
        // TaskRejectedException. Because createRun() calls computeRunAsync() AFTER
        // saving the DRAFT run, the caller will receive a 500. The run stays DRAFT
        // permanently — operators should monitor queue saturation via metrics.
        executor.initialize();
        return executor;
    }

    /**
     * Bulk report generation (e.g. the personal-file form pack over many employees).
     *
     * Deliberately narrow: every report goes through the single shared Gotenberg sidecar,
     * which also serves interactive one-off report requests. A wide pool here would let a
     * background export saturate that sidecar and make the UI feel broken for everyone
     * else. One worker per language is enough — the job itself iterates employees
     * sequentially, and sys_job_run's (job_type, period) lock already stops two runs of
     * the same language overlapping.
     */
    @Bean(name = "reportTaskExecutor")
    public Executor reportTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(20);
        executor.setThreadNamePrefix("Report-Bulk-");
        executor.setTaskDecorator(ActorContext::wrap);
        executor.initialize();
        return executor;
    }

    /**
     * H1 fix: Catches any uncaught exception from an @Async void method and logs
     * it with full context (class, method, args). Without this, Spring prints only
     * a one-line warning with no stack trace.
     */
    @Override
    public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
        return new AsyncUncaughtExceptionHandler() {
            @Override
            public void handleUncaughtException(Throwable ex, Method method, Object... params) {
                log.error("[ASYNC] Uncaught exception in @Async method '{}.{}' with params {}: {}",
                        method.getDeclaringClass().getSimpleName(),
                        method.getName(),
                        params,
                        ex.getMessage(),
                        ex);
            }
        };
    }
}

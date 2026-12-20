package com.techenglish.common.db;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.stereotype.Component;

import java.sql.SQLException;
import java.util.concurrent.ThreadLocalRandom;

/**
 * SQLite 同时只允许一个写事务。WAL 模式下两个延迟事务都先读后写时，后写的一方
 * 会立即收到 SQLITE_BUSY（走不到 busy_timeout 等待），表现为并发请求偶发 500。
 * 在事务代理外层重试整个已回滚的事务；order 必须小于 TransactionInterceptor
 * 的 LOWEST_PRECEDENCE，这样每次重试才会开启一个全新事务。
 */
@Aspect
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10)
public class SqliteBusyRetryAspect {

    private static final Logger log = LoggerFactory.getLogger(SqliteBusyRetryAspect.class);
    private static final int MAX_ATTEMPTS = 5;
    private static final long BASE_BACKOFF_MS = 100L;
    private static final int SQLITE_BUSY = 5;
    private static final int SQLITE_LOCKED = 6;

    @Around("@annotation(org.springframework.transaction.annotation.Transactional)"
            + " || @within(org.springframework.transaction.annotation.Transactional)")
    public Object retryOnBusy(ProceedingJoinPoint joinPoint) throws Throwable {
        for (int attempt = 1; ; attempt++) {
            try {
                return joinPoint.proceed();
            } catch (Throwable ex) {
                if (attempt >= MAX_ATTEMPTS || !isSqliteBusy(ex)) {
                    throw ex;
                }
                long delay = BASE_BACKOFF_MS * attempt
                        + ThreadLocalRandom.current().nextLong(BASE_BACKOFF_MS);
                log.debug("SQLite busy on {} (attempt {}/{}), retrying in {}ms",
                        joinPoint.getSignature().toShortString(), attempt, MAX_ATTEMPTS, delay);
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw ex;
                }
            }
        }
    }

    static boolean isSqliteBusy(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof ConcurrencyFailureException) {
                return true;
            }
            if (current instanceof SQLException sqlException) {
                if (sqlException.getErrorCode() == SQLITE_BUSY
                        || sqlException.getErrorCode() == SQLITE_LOCKED) {
                    return true;
                }
                String message = sqlException.getMessage();
                if (message != null && (message.contains("SQLITE_BUSY")
                        || message.contains("SQLITE_LOCKED")
                        || message.contains("database is locked"))) {
                    return true;
                }
            }
            if (current.getCause() == current) {
                break;
            }
            current = current.getCause();
        }
        return false;
    }
}

package com.event.backend.modules.auth.service;

import com.event.backend.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoginAttemptLimiterTest {

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-12-16T09:00:00Z");

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }
    }

    private final MutableClock clock = new MutableClock();
    private final LoginAttemptLimiter limiter = new LoginAttemptLimiter(clock);

    private void fail(String email, String address, int times) {
        for (int index = 0; index < times; index++) {
            limiter.reserve(email, address);
        }
    }

    @Test
    void theSixthAttemptForTheSameEmailFromTheSameAddressIsRefusedWithTheWaitTime() {
        fail("a@example.com", "10.0.0.1", 5);

        assertThatThrownBy(() -> limiter.reserve("a@example.com", "10.0.0.1"))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS))
                .hasMessageContaining("15 นาที");
    }

    @Test
    void anotherAddressOrAnotherEmailIsNotLockedByThoseFailures() {
        fail("a@example.com", "10.0.0.1", 5);

        assertThatCode(() -> limiter.reserve("a@example.com", "10.0.0.2")).doesNotThrowAnyException();
        assertThatCode(() -> limiter.reserve("b@example.com", "10.0.0.1")).doesNotThrowAnyException();
    }

    @Test
    void oneAddressTryingManyEmailsIsStoppedAtTheAddressLimit() {
        for (int index = 0; index < 20; index++) {
            fail("user" + index + "@example.com", "10.0.0.9", 1);
        }

        assertThatThrownBy(() -> limiter.reserve("fresh@example.com", "10.0.0.9"))
                .isInstanceOf(BusinessException.class);
        assertThatCode(() -> limiter.reserve("fresh@example.com", "10.0.0.8")).doesNotThrowAnyException();
    }

    @Test
    void theLockEndsWhenTheWindowPassesAndASuccessClearsTheAccountCount() {
        fail("a@example.com", "10.0.0.1", 5);
        clock.advance(Duration.ofMinutes(16));

        assertThatCode(() -> limiter.reserve("a@example.com", "10.0.0.1")).doesNotThrowAnyException();

        fail("a@example.com", "10.0.0.1", 4);
        limiter.succeeded("a@example.com", "10.0.0.1");
        fail("a@example.com", "10.0.0.1", 4);
        assertThatCode(() -> limiter.reserve("a@example.com", "10.0.0.1")).doesNotThrowAnyException();
    }

    @Test
    void parallelRequestsCannotExceedTheLimit() throws Exception {
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(16);
        java.util.concurrent.atomic.AtomicInteger allowed = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.List<java.util.concurrent.Future<?>> tasks = new java.util.ArrayList<>();
        for (int index = 0; index < 200; index++) {
            tasks.add(pool.submit(() -> {
                start.await();
                try {
                    limiter.reserve("a@example.com", "10.0.0.1");
                    allowed.incrementAndGet();
                } catch (BusinessException refused) {
                    // ถูกจำกัด
                }
                return null;
            }));
        }
        start.countDown();
        for (java.util.concurrent.Future<?> task : tasks) {
            task.get();
        }
        pool.shutdown();

        assertThat(allowed.get()).isEqualTo(LoginAttemptLimiter.MAX_PER_ACCOUNT);
    }

    @Test
    void aRefundGivesTheReservedAttemptBackAndRefusedAttemptsAreNotCounted() {
        fail("a@example.com", "10.0.0.1", 5);
        assertThatThrownBy(() -> limiter.reserve("a@example.com", "10.0.0.1")).isInstanceOf(BusinessException.class);

        limiter.refund("a@example.com", "10.0.0.1");

        assertThatCode(() -> limiter.reserve("a@example.com", "10.0.0.1")).doesNotThrowAnyException();
        assertThatThrownBy(() -> limiter.reserve("a@example.com", "10.0.0.1")).isInstanceOf(BusinessException.class);
    }
}

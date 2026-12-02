/*
 *
 *  Copyright 2026 Robert Winkler
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 *
 */
package io.github.resilience4j.retry;

import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.core.functions.Either;
import io.github.resilience4j.retry.internal.RetryImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongUnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClientJitterIntervalFunctionTest {

    private static final LongUnaryOperator NO_JITTER = backoff -> backoff;

    private static final IntervalFunction DEFAULT_BACKOFF = IntervalFunction.of(100L);
    private static final IntervalFunction PREMIUM_BACKOFF = IntervalFunction.of(20L);

    private final List<Long> sleeps = new ArrayList<>();

    @BeforeEach
    void recordSleeps() {
        RetryImpl.setSleepFunction(sleeps::add);
    }

    @AfterEach
    void restoreSleep() {
        RetryImpl.setSleepFunction(Thread::sleep);
    }

    private static ClientJitterIntervalFunction<Object> withoutJitter() {
        return new ClientJitterIntervalFunction<>(DEFAULT_BACKOFF,
            Map.of("premium", PREMIUM_BACKOFF), NO_JITTER);
    }

    private static Either<Throwable, Object> failureOf(String clientId) {
        return Either.left(new ClientAwareException(clientId, new IOException()));
    }

    // ---- backoff selection ----

    @Test
    void shouldUseClientSpecificBackoffForKnownClient() {
        assertThat(withoutJitter().apply(1, failureOf("premium"))).isEqualTo(20L);
    }

    @Test
    void shouldUseDefaultBackoffForUnknownClient() {
        assertThat(withoutJitter().apply(1, failureOf("someone-else"))).isEqualTo(100L);
    }

    @Test
    void shouldUseDefaultBackoffWhenExceptionHasNoClientId() {
        assertThat(withoutJitter().apply(1, Either.left(new IOException()))).isEqualTo(100L);
    }

    @Test
    void shouldUseDefaultBackoffWhenOutcomeIsNull() {
        assertThat(withoutJitter().apply(1, null)).isEqualTo(100L);
    }

    @Test
    void shouldPassAttemptToClientBackoff() {
        ClientJitterIntervalFunction<Object> function = new ClientJitterIntervalFunction<>(
            DEFAULT_BACKOFF,
            Map.of("premium", IntervalFunction.ofExponentialBackoff(10L, 2.0)),
            NO_JITTER);

        assertThat(function.apply(1, failureOf("premium"))).isEqualTo(10L);
        assertThat(function.apply(2, failureOf("premium"))).isEqualTo(20L);
        assertThat(function.apply(3, failureOf("premium"))).isEqualTo(40L);
    }

    // ---- client id lookup ----

    @Test
    void shouldFindClientIdInCauseChain() {
        Throwable wrapped = new CompletionException(
            new RuntimeException(new ClientAwareException("premium", new IOException())));

        assertThat(ClientJitterIntervalFunction.findClientId(Either.left(wrapped))).isEqualTo("premium");
        assertThat(withoutJitter().apply(1, Either.left(wrapped))).isEqualTo(20L);
    }

    @Test
    void shouldStopOnCyclicCauseChain() {
        RuntimeException first = new RuntimeException();
        RuntimeException second = new RuntimeException(first);
        first.initCause(second);

        assertThat(ClientJitterIntervalFunction.findClientId(Either.left(first))).isNull();
    }

    @Test
    void shouldFindClientIdOnClientAwareResult() {
        Either<Throwable, Object> rejectedResult = Either.right(new ClientResponse("premium", 503));

        assertThat(withoutJitter().apply(1, rejectedResult)).isEqualTo(20L);
    }

    @Test
    void shouldUseDefaultBackoffForPlainResult() {
        assertThat(withoutJitter().apply(1, Either.right("plain result"))).isEqualTo(100L);
    }

    // ---- jitter ----

    @Test
    void fullJitterShouldStayWithinZeroAndBackoff() {
        for (int i = 0; i < 1_000; i++) {
            assertThat(ClientJitterIntervalFunction.fullJitter(50L)).isBetween(0L, 50L);
        }
    }

    @Test
    void fullJitterShouldProduceDifferentValues() {
        long first = ClientJitterIntervalFunction.fullJitter(1_000_000L);
        boolean sawDifferentValue = false;
        for (int i = 0; i < 100 && !sawDifferentValue; i++) {
            sawDifferentValue = ClientJitterIntervalFunction.fullJitter(1_000_000L) != first;
        }
        assertThat(sawDifferentValue).isTrue();
    }

    @Test
    void fullJitterShouldHandleEdgeValues() {
        assertThat(ClientJitterIntervalFunction.fullJitter(0L)).isZero();
        assertThat(ClientJitterIntervalFunction.fullJitter(-5L)).isZero();
        assertThat(ClientJitterIntervalFunction.fullJitter(Long.MAX_VALUE)).isNotNegative();
    }

    @Test
    void publicFactoryShouldApplyFullJitterToClientBackoff() {
        ClientJitterIntervalFunction<Object> function = ClientJitterIntervalFunction.of(
            DEFAULT_BACKOFF, Map.of("premium", PREMIUM_BACKOFF));

        for (int i = 0; i < 1_000; i++) {
            assertThat(function.apply(1, failureOf("premium"))).isBetween(0L, 20L);
            assertThat(function.apply(1, failureOf("other"))).isBetween(0L, 100L);
        }
    }

    // ---- validation ----

    @Test
    void nullDefaultBackoffShouldFail() {
        assertThatThrownBy(() -> ClientJitterIntervalFunction.of(null))
            .isInstanceOf(NullPointerException.class)
            .hasMessage("defaultBackoff must not be null");
    }

    @Test
    void nullClientBackoffsShouldFail() {
        assertThatThrownBy(() -> ClientJitterIntervalFunction.of(DEFAULT_BACKOFF, null))
            .isInstanceOf(NullPointerException.class)
            .hasMessage("clientBackoffs must not be null");
    }

    @Test
    void blankClientIdInBackoffsShouldFail() {
        assertThatThrownBy(() -> ClientJitterIntervalFunction.of(DEFAULT_BACKOFF, Map.of(" ", PREMIUM_BACKOFF)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("clientBackoffs must not contain a blank clientId");
    }

    @Test
    void nullBackoffForClientShouldFail() {
        Map<String, IntervalFunction> backoffs = new HashMap<>();
        backoffs.put("premium", null);

        assertThatThrownBy(() -> ClientJitterIntervalFunction.of(DEFAULT_BACKOFF, backoffs))
            .isInstanceOf(NullPointerException.class);
    }

    @Test
    void laterChangesToBackoffMapShouldBeIgnored() {
        Map<String, IntervalFunction> backoffs = new HashMap<>();
        backoffs.put("premium", PREMIUM_BACKOFF);
        ClientJitterIntervalFunction<Object> function =
            new ClientJitterIntervalFunction<>(DEFAULT_BACKOFF, backoffs, NO_JITTER);

        backoffs.put("premium", IntervalFunction.of(999L));

        assertThat(function.apply(1, failureOf("premium"))).isEqualTo(20L);
    }

    // ---- end to end through Retry ----

    @Test
    void retryShouldWaitWithClientSpecificBackoff() {
        Retry retry = Retry.of("client-jitter", RetryConfig.custom()
            .maxAttempts(3)
            .intervalBiFunction(withoutJitter())
            .build());
        AtomicInteger calls = new AtomicInteger();

        String result = retry.executeSupplier(() -> {
            if (calls.incrementAndGet() < 3) {
                throw new ClientAwareException("premium", new IOException("boom"));
            }
            return "ok";
        });

        assertThat(result).isEqualTo("ok");
        assertThat(calls).hasValue(3);
        assertThat(sleeps).containsExactly(20L, 20L);
    }

    @Test
    void retryShouldUseDefaultBackoffForUnknownClient() {
        Retry retry = Retry.of("client-jitter", RetryConfig.custom()
            .maxAttempts(2)
            .intervalBiFunction(withoutJitter())
            .build());
        AtomicInteger calls = new AtomicInteger();

        retry.executeSupplier(() -> {
            if (calls.incrementAndGet() < 2) {
                throw new ClientAwareException("unknown", new IOException("boom"));
            }
            return "ok";
        });

        assertThat(sleeps).containsExactly(100L);
    }

    @Test
    void retryOnResultShouldUseClientSpecificBackoff() {
        RetryConfig config = RetryConfig.<ClientResponse>custom()
            .maxAttempts(2)
            .retryOnResult(response -> response.status() == 503)
            .intervalBiFunction(new ClientJitterIntervalFunction<>(
                DEFAULT_BACKOFF, Map.of("premium", PREMIUM_BACKOFF), NO_JITTER))
            .build();
        Retry retry = Retry.of("client-jitter", config);
        AtomicInteger calls = new AtomicInteger();

        ClientResponse response = retry.executeSupplier(() ->
            calls.incrementAndGet() < 2 ? new ClientResponse("premium", 503) : new ClientResponse("premium", 200));

        assertThat(response.status()).isEqualTo(200);
        assertThat(sleeps).containsExactly(20L);
    }

    @Test
    void retryShouldRethrowClientAwareExceptionAfterMaxAttempts() {
        Retry retry = Retry.of("client-jitter", RetryConfig.custom()
            .maxAttempts(2)
            .intervalBiFunction(withoutJitter())
            .build());

        assertThatThrownBy(() -> retry.executeSupplier(() -> {
            throw new ClientAwareException("premium", new IOException("boom"));
        }))
            .isInstanceOf(ClientAwareException.class)
            .hasCauseInstanceOf(IOException.class);
        assertThat(sleeps).containsExactly(20L);
    }

    private record ClientResponse(String clientId, int status) implements ClientAware {

        @Override
        public String getClientId() {
            return clientId;
        }
    }
}

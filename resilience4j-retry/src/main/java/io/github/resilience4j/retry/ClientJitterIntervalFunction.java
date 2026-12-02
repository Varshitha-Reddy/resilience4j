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

import io.github.resilience4j.core.IntervalBiFunction;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.core.functions.Either;
import io.github.resilience4j.core.lang.Nullable;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.LongUnaryOperator;

/**
 * An {@link IntervalBiFunction} that picks a backoff per client and applies "full jitter" to it.
 * <p>
 * The client is identified from the retry outcome:
 * <ul>
 *     <li>for a failed call, the first {@link ClientAware} exception in the cause chain
 *     (typically a {@link ClientAwareException});</li>
 *     <li>for a result rejected by {@code retryOnResult}, the result itself if it implements
 *     {@link ClientAware}.</li>
 * </ul>
 * Clients with a configured backoff use it; unknown or unidentified clients use the default
 * backoff. The final wait is a random value in {@code [0, backoff]}, which spreads out retries of
 * clients that failed at the same time.
 * <pre>{@code
 * RetryConfig config = RetryConfig.custom()
 *     .intervalBiFunction(ClientJitterIntervalFunction.of(
 *         IntervalFunction.ofExponentialBackoff(100, 2.0, 10_000),
 *         Map.of("premium-client", IntervalFunction.ofExponentialBackoff(50, 2.0, 2_000))))
 *     .build();
 * }</pre>
 *
 * @param <T> the result type of the retried call
 */
public final class ClientJitterIntervalFunction<T> implements IntervalBiFunction<T> {

    private static final LongUnaryOperator FULL_JITTER = ClientJitterIntervalFunction::fullJitter;

    private final IntervalFunction defaultBackoff;
    private final Map<String, IntervalFunction> clientBackoffs;
    private final LongUnaryOperator jitter;

    ClientJitterIntervalFunction(IntervalFunction defaultBackoff,
                                 Map<String, IntervalFunction> clientBackoffs,
                                 LongUnaryOperator jitter) {
        this.defaultBackoff = Objects.requireNonNull(defaultBackoff, "defaultBackoff must not be null");
        Objects.requireNonNull(clientBackoffs, "clientBackoffs must not be null");
        clientBackoffs.keySet().forEach(clientId -> {
            if (clientId != null && clientId.isBlank()) {
                throw new IllegalArgumentException("clientBackoffs must not contain a blank clientId");
            }
        });
        // Map.copyOf rejects null keys and null values with a NullPointerException
        this.clientBackoffs = Map.copyOf(clientBackoffs);
        this.jitter = Objects.requireNonNull(jitter, "jitter must not be null");
    }

    /**
     * Creates a function that uses the same backoff for every client, with full jitter applied.
     *
     * @param defaultBackoff backoff used for every client
     * @param <T>            the result type of the retried call
     * @return a new ClientJitterIntervalFunction
     */
    public static <T> ClientJitterIntervalFunction<T> of(IntervalFunction defaultBackoff) {
        return new ClientJitterIntervalFunction<>(defaultBackoff, Map.of(), FULL_JITTER);
    }

    /**
     * Creates a function with per-client backoffs, with full jitter applied.
     *
     * @param defaultBackoff backoff used for clients that are not in {@code clientBackoffs} or
     *                       cannot be identified
     * @param clientBackoffs backoff per client id; copied, so later changes to the map are ignored
     * @param <T>            the result type of the retried call
     * @return a new ClientJitterIntervalFunction
     * @throws NullPointerException     if any argument, client id or backoff is null
     * @throws IllegalArgumentException if a client id is blank
     */
    public static <T> ClientJitterIntervalFunction<T> of(IntervalFunction defaultBackoff,
                                                         Map<String, IntervalFunction> clientBackoffs) {
        return new ClientJitterIntervalFunction<>(defaultBackoff, clientBackoffs, FULL_JITTER);
    }

    @Override
    public Long apply(Integer attempt, @Nullable Either<Throwable, T> outcome) {
        String clientId = findClientId(outcome);
        IntervalFunction backoff = clientId == null
            ? defaultBackoff
            : clientBackoffs.getOrDefault(clientId, defaultBackoff);
        return jitter.applyAsLong(backoff.apply(attempt));
    }

    @Nullable
    static String findClientId(@Nullable Either<Throwable, ?> outcome) {
        if (outcome == null) {
            return null;
        }
        if (outcome.isRight()) {
            Object result = outcome.get();
            return result instanceof ClientAware clientAware ? clientAware.getClientId() : null;
        }
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Throwable current = outcome.getLeft();
        while (current != null && visited.add(current)) {
            if (current instanceof ClientAware clientAware) {
                return clientAware.getClientId();
            }
            current = current.getCause();
        }
        return null;
    }

    static long fullJitter(long backoffMillis) {
        if (backoffMillis <= 0) {
            return 0;
        }
        long bound = backoffMillis == Long.MAX_VALUE ? backoffMillis : backoffMillis + 1;
        return ThreadLocalRandom.current().nextLong(bound);
    }
}

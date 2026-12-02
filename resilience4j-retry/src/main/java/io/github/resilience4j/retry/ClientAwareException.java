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

import java.util.Objects;

/**
 * Wraps a failure together with the id of the client whose call failed, so that a
 * {@link ClientJitterIntervalFunction} can compute a client-specific retry wait interval.
 * <p>
 * Note that exception based retry configuration ({@code retryExceptions}, {@code ignoreExceptions})
 * sees this wrapper, not the original exception. Use
 * {@link RetryConfig.Builder#retryOnException} with {@link #getCause()} to filter on the original
 * exception.
 */
public class ClientAwareException extends RuntimeException implements ClientAware {

    private static final long serialVersionUID = 1L;

    private final String clientId;

    /**
     * Creates an exception for a failed call of the given client.
     *
     * @param clientId the id of the client whose call failed, must not be null or blank
     * @param cause    the original failure, must not be null
     * @throws NullPointerException     if {@code clientId} or {@code cause} is null
     * @throws IllegalArgumentException if {@code clientId} is blank
     */
    public ClientAwareException(String clientId, Throwable cause) {
        super("Call failed for client '" + requireValidClientId(clientId) + "'",
            Objects.requireNonNull(cause, "cause must not be null"));
        this.clientId = clientId;
    }

    @Override
    public String getClientId() {
        return clientId;
    }

    private static String requireValidClientId(String clientId) {
        Objects.requireNonNull(clientId, "clientId must not be null");
        if (clientId.isBlank()) {
            throw new IllegalArgumentException("clientId must not be blank");
        }
        return clientId;
    }
}

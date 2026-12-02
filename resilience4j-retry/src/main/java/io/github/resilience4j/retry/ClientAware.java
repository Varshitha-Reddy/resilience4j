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

/**
 * Marks an exception or a call result as belonging to a specific client, so that a
 * {@link ClientJitterIntervalFunction} can choose the retry wait interval for that client.
 * <p>
 * Exceptions can extend {@link ClientAwareException}. Result types that are retried via
 * {@link RetryConfig.Builder#retryOnResult} can implement this interface directly.
 */
public interface ClientAware {

    /**
     * Returns the id of the client this exception or result belongs to.
     *
     * @return the id of the client the failed call or rejected result belongs to
     */
    String getClientId();
}

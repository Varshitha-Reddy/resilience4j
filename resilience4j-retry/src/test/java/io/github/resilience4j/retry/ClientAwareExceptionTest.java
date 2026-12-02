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

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClientAwareExceptionTest {

    @Test
    void shouldExposeClientIdAndCause() {
        IOException cause = new IOException("connection reset");

        ClientAwareException exception = new ClientAwareException("client-1", cause);

        assertThat(exception.getClientId()).isEqualTo("client-1");
        assertThat(exception.getCause()).isSameAs(cause);
        assertThat(exception.getMessage()).isEqualTo("Call failed for client 'client-1'");
        assertThat(exception).isInstanceOf(ClientAware.class);
    }

    @Test
    void nullClientIdShouldFail() {
        assertThatThrownBy(() -> new ClientAwareException(null, new IOException()))
            .isInstanceOf(NullPointerException.class)
            .hasMessage("clientId must not be null");
    }

    @Test
    void blankClientIdShouldFail() {
        assertThatThrownBy(() -> new ClientAwareException("  ", new IOException()))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("clientId must not be blank");
    }

    @Test
    void nullCauseShouldFail() {
        assertThatThrownBy(() -> new ClientAwareException("client-1", null))
            .isInstanceOf(NullPointerException.class)
            .hasMessage("cause must not be null");
    }
}

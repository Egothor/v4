/* *****************************************************************************
 * BSD 4-Clause License
 *
 * Copyright (c) 2026, Leo Galambos <leo.galambos@gmail.com>
 * LinkedIn: https://www.linkedin.com/in/leo-galambos/
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * 3. All advertising materials mentioning features or use of this software must
 *    display the following acknowledgement:
 *    This product includes software developed by Leo Galambos.
 *
 * 4. Neither the name of the copyright holder nor the names of contributors may
 *    be used to endorse or promote products derived from this software without
 *    specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDER AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *****************************************************************************/

package org.egothor.server.internal.secrets;

import java.util.Arrays;
import javax.security.auth.DestroyFailedException;
import javax.security.auth.Destroyable;

/**
 * Auto-closeable in-memory holder for resolved secret bytes.
 *
 * <p>The holder owns a mutable byte array and overwrites it on {@link #close()} or
 * {@link #destroy()}. Java cannot guarantee removal of copies held by providers, operating-system
 * environment blocks, parent processes, file-system caches, garbage-collected immutable strings, or
 * diagnostic tooling. This class controls only the byte array it owns.</p>
 */
public final class WipeableSecret implements AutoCloseable, Destroyable {

    private byte[] secret;
    private boolean destroyed;

    private WipeableSecret(final byte[] secret) {
        if (secret == null || secret.length == 0) {
            throw new SecretProviderException("Resolved secret must not be empty.");
        }
        this.secret = secret.clone();
    }

    /**
     * Creates a holder from caller-owned bytes.
     *
     * @param secret secret bytes to copy into this holder
     * @return wipeable secret holder
     */
    public static WipeableSecret copyOf(final byte[] secret) {
        return new WipeableSecret(secret);
    }

    /**
     * Returns a caller-owned copy of the secret bytes.
     *
     * <p>The caller is responsible for overwriting the returned array when it is no longer needed.</p>
     *
     * @return copy of the secret bytes
     * @throws SecretProviderException if this holder has been closed or destroyed
     */
    public byte[] copyBytes() {
        ensureOpen();
        return secret.clone();
    }

    /**
     * Returns whether this holder has been destroyed.
     *
     * @return {@code true} after close or destroy
     */
    @Override
    public boolean isDestroyed() {
        return destroyed;
    }

    /**
     * Overwrites the owned byte array.
     *
     * @throws DestroyFailedException never thrown by the current implementation
     */
    @Override
    public void destroy() throws DestroyFailedException {
        if (!destroyed) {
            Arrays.fill(secret, (byte) 0);
            secret = new byte[0];
            destroyed = true;
        }
    }

    /**
     * Overwrites the owned byte array.
     */
    @Override
    public void close() {
        try {
            destroy();
        } catch (final DestroyFailedException exception) {
            throw new SecretProviderException("Resolved secret could not be destroyed.", exception);
        }
    }

    @Override
    public String toString() {
        return destroyed ? "WipeableSecret[destroyed]" : "WipeableSecret[redacted]";
    }

    private void ensureOpen() {
        if (destroyed) {
            throw new SecretProviderException("Resolved secret has been destroyed.");
        }
    }
}

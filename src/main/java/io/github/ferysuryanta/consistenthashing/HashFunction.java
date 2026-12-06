package io.github.ferysuryanta.consistenthashing;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Maps a string to a position on the 64-bit hash ring.
 *
 * <p>Implementations must be deterministic and thread-safe.</p>
 */
@FunctionalInterface
public interface HashFunction {

    /**
     * Hashes a string to position on the ring.
     *
     * @param value the value to hash
     * @return a 64-bit hash of {@code value}
     */
    long hash(String value);

    /**
     * Default hash: the first 8 bytes of SHA-256. A new {@link MessageDigest}
     * is created per call because {@code MessageDigest} is not thread-safe.
     *
     * @return the default, thread-safe hash function
     */
    static HashFunction sha256() {
        return value -> {
            try {
                byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
                long result = 0;
                for (int i = 0; i < Long.BYTES; i++) {
                    result = (result << Byte.SIZE) | (digest[i] & 0xFF);
                }
                return result;
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException("SHA-256 is not available", e);
            }
        };
    }
}

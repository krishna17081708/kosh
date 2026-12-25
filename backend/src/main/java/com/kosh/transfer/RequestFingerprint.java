package com.kosh.transfer;

import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * SHA-256 of what the request MEANS (D5): recipient + amount + note. Stored next to the idempotency key, so a
 * reused key with a different request is detected (422) instead of silently replaying the wrong transfer.
 * Canonical form first: "100" and "100.00" are the same amount and must give the same fingerprint.
 */
public final class RequestFingerprint {

    private RequestFingerprint() {
    }

    public static String of(TransferRequest request) {
        String canonical = request.recipientEmail()
                + "\n" + request.amount().setScale(2, RoundingMode.UNNECESSARY).toPlainString()
                + "\n" + (request.note() == null ? "" : request.note());
        return sha256Hex(canonical);
    }

    private static String sha256Hex(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest); // 64 hex chars = CHAR(64) column
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every Java runtime", e);
        }
    }

}

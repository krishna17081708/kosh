package com.kosh;

import java.util.UUID;

/**
 * Tests share the local dev database with manual testing, so fixed emails can collide with real rows.
 * A random suffix keeps every test independent of whatever is already in the database.
 */
public final class TestData {

    private TestData() {
    }

    public static String uniqueEmail(String name) {
        return name + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }
}

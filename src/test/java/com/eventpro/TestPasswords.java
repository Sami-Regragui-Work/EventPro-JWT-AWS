package com.eventpro;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

public final class TestPasswords {
    public static final String PLAIN = "Test@123";
    public static final String ENCODED = new BCryptPasswordEncoder().encode(TestPasswords.PLAIN);

    private TestPasswords() {
    }
}

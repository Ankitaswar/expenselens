package com.expenselens.common;

import org.springframework.stereotype.Component;

/**
 * Who is making the current request.
 *
 * <p>Phase 1 has no login yet, so every request acts as the demo user (id 1, seeded in V2).
 * Phase 2 changes only this class: it will read the user id from the JWT. Services already
 * ask this class instead of hard-coding the id, so nothing else changes.
 */
@Component
public class CurrentUser {

    private static final long DEMO_USER_ID = 1L;

    public long id() {
        return DEMO_USER_ID;
    }
}

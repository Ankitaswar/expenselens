-- V2: default categories + a demo user so Phase 1 works before login exists (Phase 2).

INSERT INTO categories (user_id, name, icon) VALUES
    (NULL, 'Food & Dining', '🍔'),
    (NULL, 'Groceries',     '🛒'),
    (NULL, 'Transport',     '🚕'),
    (NULL, 'Shopping',      '🛍️'),
    (NULL, 'Bills & Utilities', '💡'),
    (NULL, 'Rent',          '🏠'),
    (NULL, 'Entertainment', '🎬'),
    (NULL, 'Health',        '💊'),
    (NULL, 'Travel',        '✈️'),
    (NULL, 'Other',         '📦');

-- Demo user: id 1, no password, so nobody can log in as it. Phase 2 replaces it with real sign-up.
INSERT INTO users (id, email, password_hash) VALUES (1, 'demo@expenselens.local', NULL);
-- Move the id counter past 1 so the next real user gets id 2.
SELECT setval(pg_get_serial_sequence('users', 'id'), (SELECT MAX(id) FROM users));

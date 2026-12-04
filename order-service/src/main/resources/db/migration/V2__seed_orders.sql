-- Dev seed data so GET /orders returns something on Day 1.
-- status must match the Java enum constant exactly (EnumType.STRING): 'PLACED', not 'placed'.
INSERT INTO orders (status, total_amount) VALUES
    ('PLACED', 49.99),
    ('PLACED', 120.00);

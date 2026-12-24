-- Ensure the seeded admin@snidel.vn account exists, is active, and uses the updated BCrypt hash.
INSERT IGNORE INTO users (firebase_uid, email, full_name, password_hash, role, status)
VALUES (
    'local:seed-admin-001',
    'admin@snidel.vn',
    'Quản trị viên SNIDEL',
    '$2a$10$gbB.Oh3bcz879a9Z32Oc7eym7em5XDeQxJ8PXkBInZPQJwiNCeygO',
    'ADMIN',
    'ACTIVE'
);

UPDATE users
SET password_hash = '$2a$10$gbB.Oh3bcz879a9Z32Oc7eym7em5XDeQxJ8PXkBInZPQJwiNCeygO',
    role = 'ADMIN',
    status = 'ACTIVE'
WHERE email = 'admin@snidel.vn';

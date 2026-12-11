-- Every hash names its algorithm, so a later algorithm can sit beside BCrypt
UPDATE identity_users SET password_hash = '{bcrypt}' || password_hash WHERE password_hash NOT LIKE '{%';

ALTER TABLE identity_users
    ADD CONSTRAINT ck_identity_users_password_hash_prefixed CHECK (password_hash LIKE '{%}%');

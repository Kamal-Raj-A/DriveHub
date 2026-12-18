ALTER TABLE users
 ADD security_version BIGINT NOT NULL DEFAULT 0,
 ADD verification VARCHAR(12) NOT NULL DEFAULT 'LEGACY',
 ADD verified_at DATETIME(6);
ALTER TABLE users ALTER COLUMN verification SET DEFAULT 'PENDING';
CREATE TABLE account_challenges (
 user_id BIGINT NOT NULL,
 purpose VARCHAR(12) NOT NULL,
 email VARCHAR(254) NOT NULL,
 digest BINARY(32) NOT NULL,
 issued_at DATETIME(6) NOT NULL,
 expires_at DATETIME(6) NOT NULL,
 attempts TINYINT NOT NULL DEFAULT 0,
 PRIMARY KEY (user_id,purpose),
 UNIQUE (digest),
 FOREIGN KEY (user_id) REFERENCES users(id)
);

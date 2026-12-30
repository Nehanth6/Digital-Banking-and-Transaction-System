CREATE TABLE users (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    email varchar(254) NOT NULL UNIQUE CHECK (email = lower(email)),
    password_hash varchar(60) NOT NULL,
    status varchar(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','SUSPENDED','CLOSED')),
    failed_count integer NOT NULL DEFAULT 0 CHECK (failed_count >= 0),
    locked_until timestamptz,
    email_verified_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE user_roles (
    user_id uuid REFERENCES users NOT NULL,
    role_id smallint REFERENCES roles NOT NULL,
    PRIMARY KEY (user_id, role_id)
);
CREATE TABLE login_attempts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid REFERENCES users,
    result varchar(12) NOT NULL CHECK (result IN ('SUCCESS','FAILED','LOCKED','INACTIVE')),
    attempted_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX attempts_user_time ON login_attempts(user_id, attempted_at DESC);
CREATE TABLE refresh_tokens (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES users,
    token_hash char(64) UNIQUE NOT NULL,
    family_id uuid NOT NULL,
    replaced_by uuid UNIQUE REFERENCES refresh_tokens,
    issued_at timestamptz NOT NULL DEFAULT now(),
    expires_at timestamptz NOT NULL CHECK (expires_at > issued_at),
    revoked_at timestamptz
);
CREATE INDEX refresh_user ON refresh_tokens(user_id);
CREATE INDEX refresh_family ON refresh_tokens(family_id);
CREATE INDEX refresh_expiry ON refresh_tokens(expires_at);
CREATE TABLE email_verification_tokens (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES users,
    token_hash char(64) UNIQUE NOT NULL,
    expires_at timestamptz NOT NULL,
    used_at timestamptz
);
CREATE UNIQUE INDEX email_verification_pending ON email_verification_tokens(user_id) WHERE used_at IS NULL;
CREATE INDEX email_verification_expiry ON email_verification_tokens(expires_at);
CREATE TABLE password_reset_tokens (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES users,
    token_hash char(64) UNIQUE NOT NULL,
    expires_at timestamptz NOT NULL,
    used_at timestamptz
);
CREATE UNIQUE INDEX password_reset_pending ON password_reset_tokens(user_id) WHERE used_at IS NULL;
CREATE INDEX password_reset_expiry ON password_reset_tokens(expires_at);

CREATE TABLE customer_profiles (
    user_id uuid PRIMARY KEY REFERENCES users(id),
    full_name varchar(100) NOT NULL,
    phone varchar(16) NOT NULL,
    birth_date date NOT NULL,
    address varchar(250) NOT NULL,
    verification_status varchar(10) NOT NULL DEFAULT 'PENDING'
        CHECK (verification_status IN ('PENDING','VERIFIED','REJECTED')),
    submission_id uuid UNIQUE NOT NULL DEFAULT gen_random_uuid(),
    submitted_at timestamptz NOT NULL DEFAULT now(),
    reviewed_by uuid REFERENCES users(id),
    reviewed_at timestamptz,
    CHECK ((verification_status='PENDING') = (reviewed_by IS NULL)),
    CHECK ((reviewed_by IS NULL) = (reviewed_at IS NULL)),
    CHECK (reviewed_by <> user_id)
);
CREATE INDEX profile_queue ON customer_profiles(verification_status,submitted_at,user_id);
CREATE INDEX profile_reviewer ON customer_profiles(reviewed_by);

CREATE SEQUENCE account_numbers START 100000000001 MAXVALUE 999999999999;
CREATE TABLE bank_accounts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id uuid REFERENCES customer_profiles(user_id),
    number varchar(12) UNIQUE,
    account_type varchar(10) NOT NULL CHECK (account_type IN ('SAVINGS','CURRENT','CLEARING')),
    currency varchar(3) NOT NULL DEFAULT 'INR' CHECK (currency='INR'),
    balance numeric(19,2) NOT NULL DEFAULT 0,
    status varchar(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','ACTIVE','SUSPENDED','REJECTED')),
    opened_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    version bigint NOT NULL DEFAULT 0,
    reviewed_by uuid REFERENCES users(id),
    status_changed_by uuid REFERENCES users(id),
    CHECK (customer_id <> reviewed_by),
    CHECK ((account_type='CLEARING') = (customer_id IS NULL)),
    CHECK (account_type='CLEARING' OR balance >= 0),
    CHECK (account_type='CLEARING' OR ((status='PENDING') = (reviewed_by IS NULL))),
    CHECK ((status IN ('ACTIVE','SUSPENDED')) = (number IS NOT NULL)),
    CHECK ((number IS NULL) = (opened_at IS NULL)),
    CHECK (opened_at IS NOT NULL OR balance=0)
);
CREATE UNIQUE INDEX one_clearing ON bank_accounts(currency) WHERE account_type='CLEARING';
CREATE UNIQUE INDEX pending_type ON bank_accounts(customer_id,account_type) WHERE status='PENDING';
CREATE INDEX account_owner ON bank_accounts(customer_id,created_at,id);
CREATE INDEX account_queue ON bank_accounts(status,created_at,id);
CREATE INDEX account_reviewer ON bank_accounts(reviewed_by);
CREATE INDEX account_admin ON bank_accounts(status_changed_by);

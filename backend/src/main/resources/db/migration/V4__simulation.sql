INSERT INTO bank_accounts(account_type,number,status,opened_at)
VALUES ('CLEARING','000000000000','ACTIVE',now());

CREATE TABLE beneficiaries (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id uuid NOT NULL REFERENCES customer_profiles,
    destination_id uuid NOT NULL REFERENCES bank_accounts,
    nickname varchar(50) NOT NULL,
    status text NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','APPROVED','REJECTED')),
    reviewer_id uuid REFERENCES users,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(customer_id,destination_id)
);
CREATE TABLE transaction_limits (
    currency text PRIMARY KEY CHECK(currency='INR'),
    per_transaction numeric(19,2) NOT NULL CHECK(per_transaction>0),
    daily_transfer numeric(19,2) NOT NULL CHECK(daily_transfer>0),
    daily_withdrawal numeric(19,2) NOT NULL CHECK(daily_withdrawal>0),
    daily_count int NOT NULL CHECK(daily_count>0),
    updated_by uuid REFERENCES users,
    updated_at timestamptz NOT NULL DEFAULT now()
);
INSERT INTO transaction_limits VALUES ('INR',100000,200000,50000,20);

CREATE TABLE transactions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    reference uuid NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    actor_id uuid NOT NULL REFERENCES users,
    idempotency_key uuid NOT NULL,
    request_hash text NOT NULL,
    type text NOT NULL CHECK(type IN ('TRANSFER','DEPOSIT','WITHDRAWAL','REVERSAL')),
    source_id uuid NOT NULL REFERENCES bank_accounts,
    destination_id uuid NOT NULL REFERENCES bank_accounts,
    amount numeric(19,2) NOT NULL CHECK(amount>0),
    currency text NOT NULL DEFAULT 'INR' CHECK(currency='INR'),
    reversal_of uuid UNIQUE REFERENCES transactions,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK ((type='REVERSAL')=(reversal_of IS NOT NULL)),
    CHECK (source_id<>destination_id),
    UNIQUE(actor_id,idempotency_key)
);
CREATE INDEX debit_time ON transactions(source_id,created_at,id);
CREATE INDEX credit_time ON transactions(destination_id,created_at,id);
CREATE TABLE ledger_entries (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transaction_id uuid NOT NULL REFERENCES transactions,
    account_id uuid NOT NULL REFERENCES bank_accounts,
    side text NOT NULL CHECK(side IN ('DEBIT','CREDIT')),
    amount numeric(19,2) NOT NULL CHECK(amount>0),
    balance_after numeric(19,2) NOT NULL,
    UNIQUE(transaction_id,side)
);
CREATE INDEX statement_order ON ledger_entries(account_id,id);

CREATE FUNCTION check_pair() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF (SELECT count(*) FROM ledger_entries WHERE transaction_id=NEW.id AND amount=NEW.amount
        AND account_id=CASE WHEN side='DEBIT' THEN NEW.source_id ELSE NEW.destination_id END) <> 2
    THEN RAISE EXCEPTION 'Incomplete posting'; END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER paired AFTER INSERT ON transactions DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW EXECUTE FUNCTION check_pair();

CREATE TABLE notifications (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES users,
    transaction_id uuid REFERENCES transactions,
    message text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    read_at timestamptz
);
CREATE INDEX inbox ON notifications(user_id,created_at,id);
CREATE TABLE audit_logs (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_id uuid REFERENCES users,
    action text NOT NULL,
    resource_id text NOT NULL,
    result text NOT NULL DEFAULT 'SUCCESS',
    created_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX audit_actor ON audit_logs(actor_id,id);
CREATE FUNCTION immutable_record() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Append-only history'; END $$;
CREATE TRIGGER audit_history BEFORE UPDATE OR DELETE ON audit_logs FOR EACH ROW EXECUTE FUNCTION immutable_record();
CREATE TRIGGER transaction_history BEFORE UPDATE OR DELETE ON transactions FOR EACH ROW EXECUTE FUNCTION immutable_record();
CREATE TRIGGER ledger_history BEFORE UPDATE OR DELETE ON ledger_entries FOR EACH ROW EXECUTE FUNCTION immutable_record();

CREATE FUNCTION review_history() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_TABLE_NAME='customer_profiles' THEN
        INSERT INTO audit_logs(actor_id,action,resource_id)
        VALUES (coalesce(NEW.reviewed_by,NEW.user_id),'PROFILE '||NEW.verification_status,NEW.user_id);
    ELSE
        INSERT INTO audit_logs(actor_id,action,resource_id)
        VALUES (coalesce(NEW.status_changed_by,NEW.reviewed_by,NEW.customer_id),'ACCOUNT '||NEW.status,NEW.id);
    END IF;
    RETURN NULL;
END $$;
CREATE TRIGGER profile_events AFTER INSERT OR UPDATE OF verification_status ON customer_profiles
FOR EACH ROW EXECUTE FUNCTION review_history();
CREATE TRIGGER account_events AFTER INSERT OR UPDATE OF status ON bank_accounts
FOR EACH ROW EXECUTE FUNCTION review_history();

CREATE TABLE suspicious_activity_alerts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    transaction_id uuid NOT NULL UNIQUE REFERENCES transactions,
    rule text NOT NULL,
    status text NOT NULL DEFAULT 'OPEN' CHECK(status IN ('OPEN','ESCALATED','RESOLVED')),
    reviewer_id uuid REFERENCES users,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    reviewed_at timestamptz
);
CREATE TABLE support_tickets (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id uuid NOT NULL REFERENCES users,
    assignee_id uuid REFERENCES users,
    subject varchar(100) NOT NULL,
    status text NOT NULL DEFAULT 'OPEN' CHECK(status IN ('OPEN','ASSIGNED','CLOSED')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ticket_owner ON support_tickets(customer_id,updated_at,id);
CREATE TABLE support_ticket_messages (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ticket_id uuid NOT NULL REFERENCES support_tickets,
    author_id uuid NOT NULL REFERENCES users,
    body varchar(1000) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX conversation ON support_ticket_messages(ticket_id,id);

CREATE INDEX beneficiary_destination ON beneficiaries(destination_id);
CREATE INDEX beneficiary_reviewer ON beneficiaries(reviewer_id);
CREATE INDEX beneficiary_queue ON beneficiaries(status,created_at,id);
CREATE INDEX notification_posting ON notifications(transaction_id);
CREATE INDEX alert_queue ON suspicious_activity_alerts(status,created_at,id);
CREATE INDEX alert_reviewer ON suspicious_activity_alerts(reviewer_id);
CREATE INDEX ticket_queue ON support_tickets(status,updated_at,id);
CREATE INDEX ticket_assignee ON support_tickets(assignee_id);
CREATE INDEX message_author ON support_ticket_messages(author_id);
CREATE INDEX limits_admin ON transaction_limits(updated_by);

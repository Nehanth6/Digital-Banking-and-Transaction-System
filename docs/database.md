# NexaBank data model

Schema for the local simulation. V1 installs **roles**. V2 adds users, user_roles, login_attempts, refresh_tokens, email_verification_tokens and password_reset_tokens. V3 adds customer_profiles and bank_accounts. V4 creates the remaining nine application tables and the internal clearing account. Flyway owns each incremental change. Use PostgreSQL timestamptz for time, NUMERIC(19,2) for decimal and varchar with CHECK constraints for finite states. Account and beneficiary owners reference customer_profiles.user_id. Tickets reference users directly so customers can request help before verification.

V2 stores lowercase unique email, a BCrypt hash, status, a failed-login counter and separate verification and temporary lock timestamps. The join to roles maps database names to ROLE_ authorities. Both one-time token tables use partial unique indexes to allow one unused row per user. Token hashes are 64 hex characters. The application locks users before issuing or consuming proofs, rotating sessions, counting failures and revoking sessions. Retain revoked rows for replay detection. The mail sandbox contains test secrets and stays outside the schema and Git.

```mermaid
erDiagram
    users {
        uuid id PK
        string email UK
        string password_hash
        string status
        int failed_count
        time locked_until "nullable"
        time email_verified_at "nullable"
        time created_at
    }
    roles {
        smallint id PK
        string name UK
    }
    user_roles {
        uuid user_id PK, FK
        smallint role_id PK, FK
    }
    customer_profiles {
        uuid user_id PK, FK
        string full_name
        string phone
        date birth_date
        string address
        string verification_status
        uuid submission_id UK
        time submitted_at
        uuid reviewed_by FK "nullable"
        time reviewed_at "nullable"
    }
    bank_accounts {
        uuid id PK
        uuid customer_id FK "nullable"
        string number UK
        string account_type
        string currency
        decimal balance
        string status
        time opened_at "nullable"
        time created_at
        time updated_at
        bigint version
        uuid reviewed_by FK "nullable"
        uuid status_changed_by FK "nullable"
    }
    transactions {
        uuid id PK
        uuid actor_id FK
        uuid reference UK
        uuid source_id FK
        uuid destination_id FK
        decimal amount
        string currency
        string type
        uuid idempotency_key
        string request_hash
        uuid reversal_of FK, UK "nullable"
        time created_at
    }
    ledger_entries {
        bigint id PK
        uuid transaction_id FK
        uuid account_id FK
        string side
        decimal amount
        decimal balance_after
    }
    beneficiaries {
        uuid id PK
        uuid customer_id FK
        uuid destination_id FK
        string nickname
        string status
        uuid reviewer_id FK "nullable"
        time created_at
    }
    transaction_limits {
        string currency PK
        decimal per_transaction
        decimal daily_transfer
        decimal daily_withdrawal
        int daily_count
        uuid updated_by FK "nullable"
        time updated_at
    }
    notifications {
        uuid id PK
        uuid user_id FK
        uuid transaction_id FK "nullable"
        string message
        time created_at
        time read_at "nullable"
    }
    audit_logs {
        bigint id PK
        uuid actor_id FK "nullable"
        string action
        string resource_id
        string result
        time created_at
    }
    refresh_tokens {
        uuid id PK
        uuid user_id FK
        string token_hash UK
        uuid family_id
        uuid replaced_by FK, UK "nullable"
        time issued_at
        time expires_at
        time revoked_at "nullable"
    }
    login_attempts {
        uuid id PK
        uuid user_id FK "nullable"
        string result
        time attempted_at
    }
    suspicious_activity_alerts {
        uuid id PK
        uuid transaction_id FK, UK
        string rule
        string status
        uuid reviewer_id FK "nullable"
        time created_at
        time reviewed_at "nullable"
    }
    support_tickets {
        uuid id PK
        uuid customer_id FK
        uuid assignee_id FK "nullable"
        string subject
        string status
        time created_at
        time updated_at
    }
    support_ticket_messages {
        bigint id PK
        uuid ticket_id FK
        uuid author_id FK
        string body
        time created_at
    }
    password_reset_tokens {
        uuid id PK
        uuid user_id FK
        string token_hash UK
        time expires_at
        time used_at "nullable"
    }
    email_verification_tokens {
        uuid id PK
        uuid user_id FK
        string token_hash UK
        time expires_at
        time used_at "nullable"
    }
    users ||--o{ user_roles : user_id
    roles ||--o{ user_roles : role_id
    users ||--o| customer_profiles : user_id
    users |o--o{ customer_profiles : reviewed_by
    customer_profiles |o--o{ bank_accounts : customer_id
    users |o--o{ bank_accounts : reviewed_by
    users |o--o{ bank_accounts : status_changed_by
    users ||--o{ transactions : actor_id
    bank_accounts ||--o{ transactions : source_id
    bank_accounts ||--o{ transactions : destination_id
    transactions |o--o| transactions : reversal_of
    transactions ||--o{ ledger_entries : transaction_id
    bank_accounts ||--o{ ledger_entries : account_id
    customer_profiles ||--o{ beneficiaries : customer_id
    bank_accounts ||--o{ beneficiaries : destination_id
    users |o--o{ transaction_limits : updated_by
    users ||--o{ notifications : user_id
    transactions |o--o{ notifications : transaction_id
    users |o--o{ audit_logs : actor_id
    users ||--o{ refresh_tokens : user_id
    refresh_tokens |o--o| refresh_tokens : replaced_by
    users |o--o{ login_attempts : user_id
    users |o--o{ beneficiaries : reviewer_id
    transactions ||--o| suspicious_activity_alerts : transaction_id
    users |o--o{ suspicious_activity_alerts : reviewer_id
    users ||--o{ support_tickets : customer_id
    users |o--o{ support_tickets : assignee_id
    support_tickets ||--o{ support_ticket_messages : ticket_id
    users ||--o{ support_ticket_messages : author_id
    users ||--o{ password_reset_tokens : user_id
    users ||--o{ email_verification_tokens : user_id
```

## Integrity decisions

- **Identity** — Normalize email before enforcing uniqueness. The role join uses both foreign keys as its primary key. Only customers have a profile. Reviewer, assignee and approver references point to staff users. Enforce staff privileges in services. Unknown logins and system audit events may lack an actor.
- **Sessions** — Store token digests only. Rotation links a revoked token to its successor within one family. Verification and reset records expire independently and are consumed atomically.
- **Accounts** — A profile may own multiple savings or current accounts. Reserve one internal clearing account per currency with no customer. Enforce owner presence for customer accounts and nonnegative customer balances. Only clearing can carry a negative balance. Unique beneficiary pair (customer_id, destination_id).
- **Postings** — Require distinct endpoints, positive amounts and matching currency. One immutable successful transaction has exactly one debit and one credit, unique by (transaction_id, side). Use a deferred constraint trigger to check amounts, accounts and pair completeness at commit. Failed attempts have no entries. Allocate ledger IDs after locking accounts for deterministic running balances.
- **Retries and reversals** — Unique (actor_id, idempotency_key). Compare a canonical request digest before replaying a receipt. Unique non-null reversal_of prevents double compensation. Derive REVERSED for history from a successful linked reversal. Pending work stays outside the committed ledger.
- **Limits** — One policy per currency, positive caps. Compute daily usage per customer in UTC across accounts under a customer lock. Include employee withdrawals against that customer's usage.
- **Operations** — Alerts reference one transaction. Notifications may stand alone. A customer owns tickets with ordered replies by users. Audit resource IDs are polymorphic, so only the actor has a user FK. Restrict audit and financial tables against updates and deletes. Avoid cascade deletion of history.
- **Indexes** — Index referencing columns, token expiry, lowercased email, both transaction endpoints with (created_at, id), ledger (account_id, id), audit (created_at, id), notifications (user_id, created_at, id) and work queues (status, created_at, id). The local demo reads complete lists. Use cursor pagination before increasing data volume.

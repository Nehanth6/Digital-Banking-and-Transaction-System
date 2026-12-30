# Architecture and requirements

## Scope and acceptance criteria

NexaBank models a bank with fictional customers. Its central correctness problem is preventing duplicate debits and lost updates when requests overlap, time out or get retried.

| Phase | Responsibility | Acceptance criterion |
|---|---|---|
| 1 | Development environment | Readiness depends on PostgreSQL. No banking route is public. |
| 2 | Identity | Only verified customers can sign in. Rotate refresh credentials, revoke sessions and test role boundaries. |
| 3 | Accounts | Employees verify simulated profiles and review requests. Administrators control account status. Owners alone access customer views. |
| 4 | Money movement | Authorized employees handle cash. Customers debit only their active accounts. Race and rollback tests conserve funds. |
| 5 | Customer tools | Approved beneficiaries, statements, history, notifications and charts agree with the ledger. |
| 6 | Operations | Staff triage alerts and tickets. Administrators manage access, limits, analytics, audit and health. |
| 7 | Delivery | Integrate pages and API, verify security, run CI and publish deployment guidance and API examples. |

Simulation rules include INR with two decimal places, UTC days, customer-wide limits and full reversals. No real identity documents, bank integrations or external payments.

## Deployment and boundaries

```mermaid
flowchart LR
    B[Browser] -->|loopback| W[Nginx and React]
    W -->|readiness| S[Spring Security]
    S --> H[Actuator]
    H -->|JDBC| D[(PostgreSQL 17)]
    F[Flyway at startup] --> D
    S -->|/api/v1| C[MVC controllers]
    C -->|Validated DTOs| A[Application services]
    A --> R[Spring JDBC repositories]
    R --> D
    A -->|After commit| M[Local mail sandbox]
    A -->|Same transaction| N[In-app inbox]
```

A modular monolith keeps debit, credit, metadata and both ledger entries in one database transaction. No distributed commit protocol is required. The same-origin proxy avoids broad CORS rules. Production deployment needs TLS and separate credentials. Persistent volumes alone do not provide backups.

- **Spring Boot** — @SpringBootApplication starts auto-configuration and component scanning under com.nexabank. The parent POM manages compatible dependency versions. Excluding the generated login account prevents a random default password from appearing in logs.
- **Security** — The SecurityFilterChain allows readiness, CSRF bootstrap and eight explicit POST routes. Other identity routes require authentication or an exact role. Everything else is denied. Method security repeats role and principal checks behind the controller.
- **Persistence** — Flyway owns DDL. The auth repositories use parameterized JdbcTemplate calls for PostgreSQL row locks, conditional updates and INSERT ON CONFLICT. Spring transactions enlist JDBC on the JPA datasource. Hibernate remains configured for future entity modules.
- **React** — Vite builds the SPA, Tailwind styles it and Axios requests the live probe. React Router owns navigation. Forms and charts use native browser controls.

## Authentication lifecycle

```mermaid
sequenceDiagram
    participant B as React
    participant S as Spring Security and MVC
    participant D as PostgreSQL
    participant M as Mail sandbox
    B->>S: GET csrf before POST
    S-->>B: Masked CSRF token and HttpOnly cookie
    B->>S: Register with CSRF header
    S->>D: Insert BCrypt hash, CUSTOMER role and proof digest
    S->>M: Write local link after commit
    B->>S: Submit verification proof
    S->>D: Consume unused proof and verify address
    B->>S: Login
    S->>D: Lock user, check status and password, record attempt
    S-->>B: JWT plus Secure HttpOnly refresh cookie
    B->>S: GET me with bearer JWT
    S->>D: Check family and load current authorities
    S-->>B: Identity DTO
```

```mermaid
sequenceDiagram
    participant B as React
    participant S as AuthService
    participant D as PostgreSQL
    B->>S: POST refresh with CSRF and cookie
    S->>D: Resolve digest, lock owner and read session again
    alt Active session
        S->>D: Insert successor and revoke previous token
        S-->>B: New JWT and replacement cookie
    else Revoked token replay
        S->>D: Revoke all active rows for this family
        S-->>B: 401 after commit
    end
    B->>S: POST logout
    S->>D: Revoke family
    S-->>B: Clear cookie
```

**Interview notes.** An access JWT authenticates a request. Its signature protects integrity, while the payload remains readable. It carries a UUID subject, issuer, session family, unique ID and timestamps. Nimbus verifies HS256 and the issuer. The filter rejects expired tokens and reloads the user's account and roles. This intentionally costs database reads for immediate revocation. Stateless Spring sessions mean no server-side HTTP session. Refresh families remain persistent.

BCrypt at cost 12 includes its own salt and work factor. High-entropy random proofs use SHA-256 digests for lookup. A reset consumes a proof, replaces the password, clears temporary lockout and revokes all families in one transaction. A login failure returns an empty result inside the transactional service so its audit row commits before the controller issues HTTP 401. Spring proxies enforce @Transactional and @PreAuthorize on external service calls.

The browser uses Spring's [CSRF protection](https://docs.spring.io/spring-security/reference/6.5/servlet/exploits/csrf.html) with a masked response token and matching cookie. Every POST requires the X-CSRF-TOKEN header. React keeps access credentials in memory, refreshes 45 seconds early and retries a protected 401 once. A shared promise coordinates concurrent refreshes. Web Locks serialize cookie changes across supported tabs. A separate Axios instance handles refresh so it cannot recursively intercept itself.

## Package ownership

Create packages with their first behavior. Keep controllers, validated DTOs, mappers, constructor-injected services, repositories, entities and tests local to each module. Controllers return DTOs. Business services own authorization and transaction boundaries.

| Under com.nexabank | Ownership |
|---|---|
| auth, security | Identity lifecycle, tokens and request authorization |
| customer, account, beneficiary | Profiles, account state machine and approved destinations |
| transaction, ledger | Posting orchestration, limits, double entry and reconciliation |
| notification, reporting | Transactional inbox and read-only projections |
| support, admin, audit | Tickets, operational review and immutable audit history |
| config, exception, common | Infrastructure settings, Problem Details, shared value types |

## Transfer sequence

```mermaid
sequenceDiagram
    actor C as Customer
    participant API as Security and MVC
    participant T as Transfer service
    participant D as PostgreSQL
    C->>API: POST /api/v1/customer/transfers with idempotency key
    API->>T: Authenticated actor and validated DTO
    T->>D: Begin, lock customer and check actor/key
    alt Same request already committed
        D-->>T: Existing receipt
        T-->>API: Replay receipt
    else New request
        T->>D: Lock both accounts in ascending ID order
        T->>T: Recheck ownership, beneficiary, states, currency, limits and funds
        T->>D: Update balances and insert transaction and paired entries
        alt Valid commit
            D-->>T: Committed
            T-->>API: Receipt
        else Validation or persistence failure
            T->>D: Roll back all financial changes
            T-->>API: Domain error
        end
    end
    API-->>C: Receipt or sanitized Problem Details
```

Use @Transactional on a public service invoked through Spring's proxy. Throw unchecked domain exceptions to trigger rollback. Use BigDecimal with exact scale validation. Reject reused keys with different payloads. Serialize daily-limit checks across a customer's accounts. All posting paths must follow the same lock order. For cash operations use the internal clearing account as the opposite side.

Reconcile each balance with credits minus debits from inception, including clearing. Match debit and credit totals per transaction and currency. Reverse with compensating postings. Record failed attempts separately after rollback and store in-app inbox rows in the posting transaction. Customers see them on refresh after commit. No external messages are sent.

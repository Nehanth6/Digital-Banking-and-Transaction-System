# NexaBank · Digital Banking and Transaction System

[![Simulation checks](https://github.com/Nehanth6/Digital-Banking-and-Transaction-System/actions/workflows/simulation.yml/badge.svg)](https://github.com/Nehanth6/Digital-Banking-and-Transaction-System/actions/workflows/simulation.yml)

NexaBank is a full-stack banking simulator built with Java 21, Spring Boot, React and PostgreSQL. Follow a transfer from account approval through debit, credit, customer statements and administrative review.

**Use fictional data only.** All balances are simulated INR. Identity review is manual, verification emails stay in a local sandbox, and the application never connects to a payment network.

[Run locally](#run-locally) · [Dashboard gallery](#dashboard-gallery) · [Guided demo](docs/simulation.md) · [Architecture](docs/architecture.md) · [Database diagram](docs/database.md) · [API examples](#api-and-tests)

![Customer dashboard with approved savings and current accounts](docs/customer-dashboard.png)

## Explore the three roles

| Role | What you can do |
| --- | --- |
| Customer | Submit a fictional profile, request accounts, manage beneficiaries, transfer funds, export CSV statements and open support tickets. |
| Employee | Review profiles and accounts, approve beneficiaries, record cash deposits and withdrawals, triage alerts and reply to customers. |
| Administrator | Manage access and account status, set transaction limits, resolve escalations, reverse postings and reconcile balances against the ledger. |

## How a transfer works

Suppose a customer deposits INR 30,000 into savings and sends INR 550.25 to a current account. The two balances become INR 29,449.75 and INR 550.25. Each account statement shows its side of the same transfer under one reference.

1. Spring Security authenticates the caller. The [posting service](backend/src/main/java/com/nexabank/banking/PostingService.java) checks the actor and request key. An identical retry returns the existing receipt. Reusing a key for different instructions returns a conflict.
2. PostgreSQL locks both accounts in ID order. The service checks ownership, beneficiary approval, available funds and customer-wide daily limits.
3. One database transaction updates both balances, writes paired ledger entries and records notifications and an audit event. A [deferred database trigger](backend/src/main/resources/db/migration/V4__simulation.sql) checks the pair at commit.
4. An administrator can reverse a transaction once through an opposite posting. The original entries remain available for review.

## Dashboard gallery

### Employee cash desk

Employees enter the simulated account number and amount. The policy panel shows the current limits.

![Employee cash desk with a simulated deposit and transaction limits](docs/employee-dashboard.png)

### Administrator reports

The report compares account balances with ledger totals and summarizes volume by transaction type.

![Administrator dashboard with ledger reconciliation and a transaction volume chart](docs/admin-dashboard.png)

### Statements and transaction history

![Customer account statement with credit and debit totals, transfer references and CSV export](docs/statements.png)

<details>
<summary>More screenshots — sign-in, mobile views, approvals, alerts and support</summary>

| Sign in | Profile review |
| --- | --- |
| ![Sign in](docs/login.png) | ![Employee profile review](docs/employee-review.png) |

| Account management | Transaction review |
| --- | --- |
| ![Account management](docs/admin-accounts.png) | ![Transaction review](docs/activity.png) |

| Alert escalation | Support conversation |
| --- | --- |
| ![Escalated simulated alert](docs/alerts.png) | ![Customer support conversation](docs/support.png) |

| Mobile registration | Mobile transfer |
| --- | --- |
| <img src="docs/register-mobile.png" width="290" alt="Mobile registration"> | <img src="docs/transfer-mobile.png" width="290" alt="Mobile transfer"> |

</details>

## Run locally

Install Git and Docker Desktop with Linux containers. Start Docker, then run these commands in PowerShell.

```powershell
git clone https://github.com/Nehanth6/Digital-Banking-and-Transaction-System.git
Set-Location .\Digital-Banking-and-Transaction-System
.\scripts\Initialize-Dev.ps1
docker compose config --quiet
docker compose up --build -d
docker compose ps
```

Wait for the [readiness endpoint](http://localhost:8080/actuator/health/readiness) to report `UP`, then open [NexaBank](http://localhost:8080/login). If port 8080 is occupied, change `WEB_PORT` in `.env` before starting Compose and use that port in both URLs.

The setup script generates local passwords in the ignored `.env` file. Copy the value after the first equals sign for the account you want. Keep the file private.

| Demo email | Password variable |
| --- | --- |
| `customer@nexabank.test` | `DEMO_CUSTOMER_PASSWORD` |
| `employee@nexabank.test` | `DEMO_EMPLOYEE_PASSWORD` |
| `admin@nexabank.test` | `DEMO_ADMIN_PASSWORD` |

**First visit** — Start with the customer profile. Switch to the employee dashboard to approve it. Use separate browser profiles for simultaneous roles, or sign out between roles. Refresh after another user acts. The [guided demo](docs/simulation.md) explains how to recreate the screenshots from an empty database.

Stop the application with `docker compose down`. The database volume retains your simulated accounts. See [development setup](docs/setup.md) for native builds, email verification and troubleshooting.

## Architecture

```mermaid
flowchart LR
    Browser["Browser"] --> Web["Nginx + React 19"]
    Web -->|REST API| API["Spring Boot 3.5 + Spring Security"]
    API -->|JDBC| DB[("PostgreSQL 17")]
    Flyway["Flyway migrations"] --> DB
    API --> Mail["Local mail sandbox"]
```

| Layer | Implementation |
| --- | --- |
| [Frontend](frontend/src) | React Router, Axios, Tailwind CSS, Vite and responsive role-specific dashboards |
| [Backend](backend/src/main/java/com/nexabank) | Java 21, Spring Boot, Spring Security, JWT access tokens, rotating refresh cookies and CSRF protection |
| [Persistence](backend/src/main/resources/db/migration) | PostgreSQL 17, four Flyway migrations and 18 application tables |
| [Delivery](compose.yaml) | Three Compose services with Nginx as the browser entry point. The API and database stay on the internal network. |

## API and tests

The [OpenAPI specification](docs/openapi.json) and [Postman collection](docs/NexaBank.postman_collection.json) cover 49 operations. Start with the [authentication guide](docs/authentication.md) for cookies and CSRF tokens.

The [backend suite](backend/src/test/java/com/nexabank) contains 20 tests. It covers role boundaries, token rotation, simultaneous withdrawals, duplicate deposits, forced rollback and ledger reconciliation. With JDK 21, Maven, Docker and Node.js 22 installed, run the following from the repository root.

```sh
mvn -B -f backend/pom.xml verify
npm --prefix frontend ci
npm --prefix frontend run build
```

The [GitHub Actions workflow](.github/workflows/simulation.yml) also builds a disposable Compose environment and runs a [Chrome walkthrough](scripts/browser-smoke.cjs) using Playwright. That walkthrough changes account access and sample data. Run it only against a fresh, disposable database.

## Scope and limitations

This project is intended for local learning and demonstrations. Alerts use a fixed INR 25,000 threshold. Dashboards load complete lists and refresh on demand. The development database uses a single bootstrap identity. Public deployment would require additional security review, separate runtime privileges and production infrastructure.

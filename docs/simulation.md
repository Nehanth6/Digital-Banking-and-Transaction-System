# Run the NexaBank simulation

Use fictional information only. All balances are simulated INR. There is no real bank, payment gateway, KYC provider, external email service or SMS connection. Verification links stay in the local mail sandbox.

## Local deployment

From the project root in Windows PowerShell, use Docker Desktop with Linux containers.

```powershell
.\scripts\Initialize-Dev.ps1
docker compose config --quiet
docker compose up --build -d
docker compose ps
Invoke-RestMethod http://localhost:8080/actuator/health/readiness
```

Wait for UP. Java can take longer to start than Nginx. Flyway applies migrations V1 through V4 on startup and retains existing data. Keep the app on loopback and keep .env private. Stop with `docker compose down`. The named volume preserves the simulation across restarts. For native setup and email sandbox instructions, see the [README](../README.md) and [authentication guide](authentication.md).

## Walk through a complete transaction

Use separate browser profiles for different roles or sign out between roles. Tabs share login state. Open [NexaBank](http://localhost:8080), sign in and select your dashboard. Press Refresh when another user completes an action.

1. **Customer** — Sign in as customer@nexabank.test using DEMO_CUSTOMER_PASSWORD. Submit fictional details under Overview.
2. **Employee** — Sign in as employee@nexabank.test using DEMO_EMPLOYEE_PASSWORD. Approve the profile under Overview.
3. **Customer** — Refresh and request both savings and current accounts. The employee can now approve both. Copy the account numbers from the customer overview after refreshing. To try a different recipient, register a second fictional customer and [open their account](accounts.md).
4. **Employee** — Under Cash desk, choose Deposit and enter the savings number and 30000. Confirm the simulated cash entry. This also creates a review alert.
5. **Customer** — Under Beneficiaries, add the current account number with a nickname. Ask the employee to approve it under Beneficiaries. Choose different accounts for the source and destination.
6. **Customer** — Refresh, open Transfer and send 550.25 from savings to current. The resulting balances should be 29449.75 and 550.25 when both started at zero. Check the receipt reference, Notifications and Statements. Filter by account and UTC dates to export a CSV. The credit and debit bars include reversals and transfers between your own accounts.
7. **Employee** — Review Activity. Under Alerts, resolve or escalate the deposit. Under Support, reply to a ticket opened by a customer and close it. The responder becomes the assignee.
8. **Admin** — Sign in as admin@nexabank.test using DEMO_ADMIN_PASSWORD. Review escalations, Reports and Audit. Check for zero ledger discrepancies. Under Activity, reverse the transfer. Confirm both original balances return and both entries are still visible. Try a simulated withdrawal at the employee cash desk.
9. **Admin** — Use Overview for individual account suspension. Users controls sign-in access and staff roles. To create another employee, register a fictional user, verify the email and assign the employee role before submitting a customer profile. Role changes revoke existing sessions. You cannot modify your own user.

## Simulation rules

- New accounts start at zero. Only employees handle cash. The internal clearing number 000000000000 appears on staff cash records. It cannot be entered as a customer account.
- Each successful posting has one debit and one credit. The database checks both at commit. Only the clearing account may carry a negative balance. A full reversal creates an opposite posting once. Both accounts must still be active and the account being debited must have enough funds.
- Initial limits are INR 100,000 per deposit, withdrawal or transfer, INR 200,000 in transfers per customer per UTC day, INR 50,000 in withdrawals and a combined 20 outbound operations. Admins can change these under Limits. Reversals do not restore daily allowances.
- A simple threshold rule flags non-reversal operations of INR 25,000 or more for staff review. It does not block the operation or establish fraud.
- Cash and transfer forms reuse a UUID when you press Retry request. A new request or page reload can generate a different key. If a response is lost, check the ledger before starting over.
- The demo uses full lists, manual refresh, browser CSV generation and a shared database bootstrap identity. Use small fictional datasets. This application is for local practice only.

## API and checks

[OpenAPI](openapi.json) and [Postman](NexaBank.postman_collection.json) contain the role-specific operations. Use the CSRF initialization and login steps in the [authentication guide](authentication.md). Set account, destination and resource IDs from the appropriate dashboard. For reversals, original is the transaction reference. Use the same key and identical body for a retry. For example, a sample POST to /api/v1/customer/transfers uses this JSON.

```json
{
  "key": "ccb1b1f2-ac76-41f3-a703-73fbb265a146",
  "account": "100000000001",
  "destination": "100000000002",
  "amount": "550.25"
}
```

The [CI workflow](../.github/workflows/simulation.yml) runs Maven verification with Testcontainers, builds React, and starts an isolated Compose project for the [Chrome smoke test](../scripts/browser-smoke.cjs). The test creates accounts and changes user access. Run it only in a disposable environment. The workflow removes its own CI volume when done. Local build commands are in the README.

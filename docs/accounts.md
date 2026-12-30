# Phase 3 · Account management

Start NexaBank as described in the [README](../README.md). Flyway applies V3 at startup. Use the three development accounts in separate browser profiles, or sign out between roles. Tabs in one browser profile share a session. After login, open the dashboard from the session page.

1. As customer, submit fictional details, including a past birth date and a phone number with 7–15 digits and an optional leading +. Never upload documents or enter real personal information.
2. As employee, review the profile. Rejected profiles can be corrected and resubmitted. Each submission gets a new review ID so an old approval cannot verify edited details. Pending and verified profiles are locked.
3. Refresh the customer dashboard. After verification, request savings or current accounts. Only one request per type may be pending at once.
4. As employee, refresh and approve or reject the request. Approval assigns a unique 12-digit number and opens the account at INR 0.00. Rejection leaves the request visible to the customer without a number. A new request is allowed.
5. As admin, suspend or reactivate an opened account. Refresh as the customer to see its status. Changes require the displayed version so stale decisions fail.

See the [simulation walkthrough](simulation.md) for deposits, withdrawals and transfers. INR is the simulation currency. Reviews are manual and have no external identity check. The local demo loads entire lists. Add cursor pagination before scaling up.

## API

See [OpenAPI](openapi.json) for paths and [authentication](authentication.md) for bearer and CSRF requirements. Dashboard reads return profiles and accounts arrays. Use the profile submission ID for profile reviews and account ID for account actions. POST actions return empty success responses. Reload after a change. A 409 indicates a conflicting state or stale action. The server derives customer ownership from the signed-in identity.

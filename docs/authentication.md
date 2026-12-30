# NexaBank Phase 2

[Architecture and sequence diagrams](architecture.md) · [Schema](database.md) · [OpenAPI](openapi.json) · [Postman](NexaBank.postman_collection.json)

## Contract

All paths below are relative to /api/v1. Inputs are JSON. A POST requires both the CSRF cookie from GET auth/csrf and the returned masked token in X-CSRF-TOKEN. Keep the same cookie jar. Registration and recovery return empty 202 responses even if the address is already registered or ineligible. The only public registration role is CUSTOMER.

| Method and route | Input | Success |
|---|---|---|
| GET auth/csrf | none | 200 token |
| POST auth/register | email, password | 202 |
| POST auth/verify-email | token | 204 |
| POST auth/resend-verification | email | 202 |
| POST auth/login | email, password | 200 accessToken, expiresIn, user and Set-Cookie |
| POST auth/refresh | refresh cookie | 200 replacement credentials |
| POST auth/logout | refresh cookie | 204 clear cookie |
| POST auth/forgot-password | email | 202 |
| POST auth/reset-password | token, password | 204 |
| GET auth/me | bearer JWT | 200 id, email, roles |
| GET customer/me | bearer with ROLE_CUSTOMER | 200 own identity |
| GET employee/me | bearer with ROLE_EMPLOYEE | 200 own identity |
| GET admin/me | bearer with ROLE_ADMIN | 200 own identity |

The last three routes demonstrate role checks without exposing other users or implementing any account workflows. Status 400 means invalid data or a stale proof, 401 means failed authentication, 403 means permission or CSRF denial and 429 means rate limited. Errors use Problem Details with code, detail, timestamp and correlationId.

Import the OpenAPI 3 JSON into a local Swagger editor or viewer. No live Swagger UI is exposed. In Postman use a private environment with local values for email, password, newPassword and code. Initialize CSRF first. The collection sets csrf and accessToken after successful requests. Use a client that honors Secure cookies on localhost or a local HTTPS proxy. Do not export credentials. For a proof, copy the part after # from the latest sandbox link. Resending invalidates the prior link. Never expose the sandbox through a public web directory.

## Local workflow

See the [PowerShell startup guide](../README.md). Initialize-Dev.ps1 fills missing secrets in .env, preserving existing values. Compose runs the dev profile. Each password is used only on first insert. Use customer@nexabank.test, employee@nexabank.test and admin@nexabank.test with the corresponding DEMO_*_PASSWORD. Existing accounts never receive a role upgrade on restart. Set the profile only on an isolated development database. A credential previously seeded into a persistent volume remains there after a profile change.

Use the exact localhost URL and a browser that accepts Secure cookies on localhost. Use HTTPS elsewhere. Open /register with fictional details, retrieve the local sandbox file, and open its link. Press Verify email, sign in, follow the role link and sign out. For recovery, use Forgot password, retrieve the new message, then set a replacement password. The one-time code is removed from the browser URL after loading. Reopen the original message if the page reloads before submission.

### Native PowerShell with an existing isolated PostgreSQL 17 database

Install JDK 21 and Maven 3.9+. Use an empty, disposable database owned by the test user. The test suite creates schema and dummy accounts. Never point it at a shared environment. Replace the database name and username if needed.

```powershell
$env:NEXA_TEST_URL = 'jdbc:postgresql://127.0.0.1:5432/nexabank_test'
$env:NEXA_TEST_USER = 'nexabank_test'
$env:NEXA_TEST_PASSWORD = (Get-Credential -UserName $env:NEXA_TEST_USER -Message 'Temporary test database').GetNetworkCredential().Password
mvn -f backend/pom.xml verify
Remove-Item Env:NEXA_TEST_URL, Env:NEXA_TEST_USER, Env:NEXA_TEST_PASSWORD
npm.cmd --prefix frontend ci
npm.cmd --prefix frontend run build
```

With Docker running, omit the three NEXA_TEST variables to select Testcontainers instead. The suite checks role catalogs, readiness, input validation, registration, verification, lockout, suspended status, JWT expiration and signature, rotation, replay, logout, reset, role checks, CSRF and throttling. Expect 20 tests, zero failures and a packaged JAR. Use JDK 21 for standard builds.

To start the backend natively against a different local database, first provision it using the POSTGRES_* values in .env. Specify a different port via DB_PORT when needed. In the project root run

```powershell
.\scripts\Initialize-Dev.ps1
Get-Content .env | ForEach-Object {
    if ($_ -match '^([A-Z_]+)=(.*)$') { [Environment]::SetEnvironmentVariable($Matches[1],$Matches[2],'Process') }
}
$env:WEB_ORIGIN = 'http://localhost:5173'
java -jar backend/target/nexabank-0.1.0.jar --server.address=127.0.0.1
```

Run `npm.cmd --prefix frontend run dev` in another shell. Open http://localhost:5173. Native messages are in .sandbox relative to the Java process. For development only, read the latest file privately. Delete expired test messages after use.

## Security decisions and limits

- New passwords require 12 or more characters, uppercase and lowercase letters, a digit, a symbol and at most 72 UTF-8 bytes. BCrypt cost 12. Five wrong passwords trigger a 15-minute lock. Sign-in errors do not distinguish an unknown address, unverified account or lock.
- Email proofs last 24 hours and resets 20 minutes. Tokens contain 32 random bytes before Base64url encoding. Sandbox files deliberately contain raw links and are sensitive. No external email is sent. Generic responses reduce enumeration but processing times are not padded.
- Access JWTs expire after 15 minutes. Refresh cookies have a rolling seven-day lifetime. Each successful use replaces the previous cookie. Replaying an old token revokes that login family. Logout revokes one family. Password reset revokes all. A valid JWT alone cannot override revocation.
- The in-memory limit is five attempts per minute for each of forgot-password and resend-verification, 30 for each other POST, per remote address and path. A reverse proxy may share one quota among clients. Production needs trusted proxy settings, shared rate limiting, TLS, key rotation, data retention jobs, a supported Spring line and a real protected mail transport.
- See [Spring Security CSRF](https://docs.spring.io/spring-security/reference/6.5/servlet/exploits/csrf.html), [OWASP password storage](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html) and [OWASP password recovery](https://cheatsheetseries.owasp.org/cheatsheets/Forgot_Password_Cheat_Sheet.html).

## File inventory

Relative to the repository root. The ignored local .env also received generated secrets.

```text
Modified
  .env.example, .gitignore, compose.yaml, README.md
  docs/architecture.md, docs/database.md
  backend/pom.xml
  backend/src/main/java/com/nexabank/security/SecurityConfiguration.java
  backend/src/test/java/com/nexabank/FoundationTest.java
  frontend/nginx.conf, frontend/vite.config.js
  frontend/src/main.jsx, frontend/src/styles.css

Created
  scripts/Initialize-Dev.ps1
  backend/src/main/resources/db/migration/V2__authentication.sql
  backend/src/main/java/com/nexabank/
    auth/
      AuthController.java, AuthService.java, AuthDtos.java
      DevAccounts.java, EmailVerificationService.java, LoginAttemptService.java
      MailSandbox.java, OneTimeTokens.java, PasswordResetService.java
      RefreshTokenRepository.java, RoleRepository.java, Secrets.java, UserRepository.java
    security/
      AuthRateFilter.java, CustomUserDetailsService.java
      JwtAuthenticationFilter.java, JwtService.java
    exception/GlobalExceptionHandler.java
  backend/src/test/java/com/nexabank/
    AuthenticationTest.java, DatabaseTest.java
    auth/LoginAttemptServiceTest.java, security/JwtServiceTest.java
  frontend/src/AuthPages.jsx, frontend/src/BankArt.jsx
  frontend/src/auth.css, frontend/src/session.jsx
  docs/authentication.md, docs/openapi.json, docs/NexaBank.postman_collection.json
  docs/login.png, docs/register-mobile.png
```

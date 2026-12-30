# Local development and troubleshooting

## Run on Windows

Use Docker Desktop running Linux containers with the Docker Compose plugin. Git is useful for version control. The container builds include Java 21, Maven and Node 22. Run PowerShell from the project directory. The first command block creates a local database password without printing it or replacing an existing file.

```powershell
Set-Location .\Digital-Banking-and-Transaction-System
docker compose version
.\scripts\Initialize-Dev.ps1
docker compose config --quiet
docker compose up --build -d
```

Open [localhost:8080](http://localhost:8080). Nginx can start before Java. Once ready, sign in with customer@nexabank.test and the DEMO_CUSTOMER_PASSWORD in your private .env file. The employee and admin accounts use the same email pattern. To verify a new registration or reset a password, copy the latest message to the ignored local sandbox and open it privately. Use only the latest link for the matching address.

```powershell
New-Item -ItemType Directory -Force .sandbox | Out-Null
docker compose cp backend:/tmp/nexabank-mail/. .sandbox
$mail = Get-ChildItem .sandbox -Filter *.txt | Sort-Object LastWriteTime -Descending | Select-Object -First 1
notepad.exe $mail.FullName
```

Visit [System status](http://localhost:8080/status) for the readiness check. In a second PowerShell window at the same path run

```powershell
docker compose ps
Invoke-RestMethod http://localhost:8080/actuator/health/readiness
docker compose exec db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "select * from roles order by id"'
docker compose down
```

Expected before shutdown — three running services, db healthy, status UP and three role rows CUSTOMER, EMPLOYEE, ADMIN. Shutdown retains the named volume. Never share .env or expanded Compose configuration.

| Variable | Local default | Meaning |
|---|---|---|
| POSTGRES_PASSWORD | required | Initial database credential shared with the backend |
| POSTGRES_USER / POSTGRES_DB | nexabank | PostgreSQL bootstrap user and database |
| WEB_PORT | 8080 | Browser port on loopback |
| JWT_SECRET | required | Base64 of 32 random bytes or more |
| SPRING_PROFILES_ACTIVE | dev in Compose | Enables dev seed accounts |
| DEMO_CUSTOMER_PASSWORD, DEMO_EMPLOYEE_PASSWORD, DEMO_ADMIN_PASSWORD | generated | Dev profile only, used on first insert |
| SANDBOX_DIR, WEB_ORIGIN | .sandbox, http://localhost:8080 | Native sandbox directory and browser origin. Compose sets both. |
| DB_HOST / DB_PORT | localhost / 5432 | Direct Java launch only. Compose sets host to db |

Compose reads .env automatically. A native Java process reads environment variables, not that file. The development database uses one bootstrap identity. Split migration and restricted runtime grants before deploying. The database and Java ports stay private in Compose.

## Build and test

For native tools use JDK 21, Maven 3.9+, Node 22.12+ and Docker Desktop for Testcontainers. The application image skips tests because the build container lacks Docker access. Run them separately.

```powershell
java -version
mvn -version
node --version
mvn -f backend/pom.xml clean verify
npm.cmd --prefix frontend ci
npm.cmd --prefix frontend run build
npm.cmd --prefix frontend run dev
```

Expect 20 passing tests and a build in frontend/dist. Testcontainers uses a disposable PostgreSQL 17 instance independently of .env. The [authentication guide](authentication.md) covers native PostgreSQL testing without Docker. Vite proxies /api and readiness to port 8080. Keep Compose running for the proxy. To exercise the failure state, stop the backend with `docker compose stop backend`, recheck /status, then run `docker compose up -d backend` and recheck after startup.

## Troubleshooting

| Symptom | Check |
|---|---|
| docker missing or daemon unavailable | Install or start Docker Desktop with Linux containers, reopen PowerShell and run docker info. |
| Port already allocated | Change WEB_PORT in .env and use that URL. Adjust the Vite proxy for native development. |
| Password authentication failed | Existing volumes keep their original password. Restore the matching local .env or rotate the database credential deliberately. |
| Service unavailable or 502 | Inspect `docker compose logs --tail 80 backend db`. Wait for Flyway, then retry. Restart frontend if backend was recreated at a new address. |
| Flyway checksum mismatch | Restore the applied migration and add a new numbered migration for changes. |
| Unsupported release 21 | Check the Java home shown by mvn -version. Point JAVA_HOME at JDK 21. |
| PowerShell blocks npm.ps1 | Use npm.cmd as shown above. |

# KAN-14 acceptance tests

These scenarios use Selenium with headless Chrome to exercise authentication, user and role administration, product and supplier catalogue operations, stock movements, internal requests, supplier orders, dashboard and low-stock alerts, single and bulk notification actions, audit history, mixed-validity CSV and XLSX imports, article image handling, and CSV, XLSX and PDF exports. Request rejection and cancellation and supplier-order cancellation scenarios assert that neither the balance nor the movement history changes.

Use Java 21, Chrome or Chromium, and an isolated StockFlow deployment with its own PostgreSQL database. Start the PostgreSQL service with a distinct Compose project and run the application from this branch against that isolated database. The scenarios create data and are intended for a disposable deployment. Use an explicit loopback HTTP port other than 8080 for the acceptance application.

Copy `.env.example` to the ignored `.env.acceptance` and set the following values for that deployment.

- `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`, and unused values for `DB_HOST_PORT` and `STOCKFLOW_HTTP_PORT`
- `STOCKFLOW_BOOTSTRAP_ADMIN_EMAIL` and `STOCKFLOW_BOOTSTRAP_ADMIN_PASSWORD` for a new database
- `STOCKFLOW_DEMO_ENABLED=true` and `STOCKFLOW_DEMO_PASSWORD` to seed the employee, department head, stock manager and catalogue fixtures
- `STOCKFLOW_ACCEPTANCE_BASE_URL` with the project's loopback HTTP URL, for example `http://127.0.0.1:18080`

To run the complete application locally for the browser suite, start PostgreSQL with this command from the repository root.

~~~sh
docker compose --env-file .env.acceptance -p stockflow-acceptance up -d --wait postgres
~~~

In a separate terminal, load the same test environment in the repository root. Point DB_URL at the isolated PostgreSQL host port and set SERVER_PORT to the unused port in STOCKFLOW_ACCEPTANCE_BASE_URL. Run the application there with the Maven Wrapper spring-boot:run goal.

Run the tests from the repository root. In PowerShell, load the test environment file into the Maven process.

~~~powershell
Get-Content .env.acceptance | ForEach-Object {
    if ($_ -match '^([A-Z][A-Z0-9_]*)=(.*)$') {
        [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2], 'Process')
    }
}
.\mvnw.cmd -Pacceptance verify
~~~

On Linux or macOS, export the same test variables and run `./mvnw -Pacceptance verify`.

Selenium Manager can resolve the ChromeDriver for installed Chrome. Set `STOCKFLOW_ACCEPTANCE_CHROME_BINARY` to select a different Chrome or Chromium executable and `STOCKFLOW_ACCEPTANCE_CHROMEDRIVER` to use an installed matching driver. The Maven `acceptance` profile runs the suite during `verify`. Reports are written to `target/acceptance/cucumber.json` and `target/failsafe-reports/`.

## Existing unit and PostgreSQL suites

Run these from the repository root. Use a separate empty test database with its own DB_URL, DB_USERNAME and DB_PASSWORD. Set STOCKFLOW_POSTGRES_TEST=true and run the Maven Wrapper test goal to include both suites.

~~~powershell
$env:STOCKFLOW_POSTGRES_TEST = 'true'
.\mvnw.cmd test
~~~

On Linux or macOS, use STOCKFLOW_POSTGRES_TEST=true ./mvnw test with the isolated database variables exported. Never point either suite at the persistent development database.
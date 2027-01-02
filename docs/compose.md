# StockFlow with Docker Compose

Copy .env.example to .env and set the PostgreSQL username and password and the first administrator’s email and password. Demo accounts are disabled by default. Set STOCKFLOW_HTTP_PORT and DB_HOST_PORT to unused loopback ports if another instance is running.

~~~sh
docker compose --profile app up -d --build --wait
docker compose --profile app ps
~~~

Open http://127.0.0.1:8080 when using the default HTTP port. Compose starts the application after PostgreSQL passes its readiness probe. The app uses postgres:5432 on the project’s default network and exposes /actuator/health. DB_URL from .env is for Java processes running on the host. The Compose app receives its own JDBC URL.

PostgreSQL stores application data, including article images, in the project’s postgres_data named volume. Stopping or replacing containers preserves that volume. The database-only command remains docker compose up -d --wait postgres.

Use an isolated project and environment file for validation. Choose distinct values for both host ports. The following sequence recreates both containers with the same test volume.

~~~sh
docker compose --env-file .env.acceptance -p stockflow-acceptance --profile app up -d --build --wait
docker compose --env-file .env.acceptance -p stockflow-acceptance --profile app up -d --force-recreate --wait
~~~

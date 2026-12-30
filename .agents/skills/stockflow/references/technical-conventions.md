# Technical conventions

## Application stack

- Java 21, a single-module Maven project with Maven Wrapper, compatible Spring Boot dependencies and standard application entrypoint under `com.stockflow`.
- Spring MVC controllers and Thymeleaf for server-rendered pages, REST endpoints for required APIs and JSON interactions, Spring Data JPA and PostgreSQL for persistence, Spring Security for authentication and authorization, Jakarta Bean Validation for forms and API inputs, Flyway migrations and Swagger/OpenAPI documentation. Use Actuator for health endpoints.
- Follow Spring conventions for constructor injection, controller/service/repository responsibilities, DTOs for web input, and configuration in `application.properties` or YAML. Organize packages by functional area (catalogue, stock, requests, security, administration, notifications, reporting) as features are added. Introduce abstractions when they solve an actual need.
- Use transactional services for stock and request decisions, including pessimistic write locking as appropriate. Use deterministic Flyway migrations as the schema authority, validated by Hibernate. Map historical soft-deleted relationships deliberately. Externalize credentials and configuration through environment variables or deployment secrets.
- Document APIs with OpenAPI as requested. Keep dependencies compatible and limited to required functionality. Choose PDF and spreadsheet libraries only when implementing those features.

## Verification and industrialization

- Use JUnit 5 and Spring Boot testing. Verify relevant business rules, access controls and transactions through unit and integration tests, including PostgreSQL behavior where needed. Keep tests deterministic and avoid live reference databases. Use Maven Wrapper for repeatable builds (`./mvnw verify`, or `./mvnw.cmd verify` on Windows).
- Dockerize the application with a Java 21 runtime and a reproducible Maven build. Docker Compose should run StockFlow and PostgreSQL, provide database readiness, persistent data and required uploads, and keep credentials outside source control.
- GitHub Actions should build and test with Java 21/Maven Wrapper and package the container as required by the approved academic pipeline. Apply deployment or registry changes only within the authorized task.
- Use Kubernetes with Minikube when deployment is requested. Keep deployment manifests simple (application Deployment and Service, PostgreSQL persistence and connectivity, ConfigMap/Secret references, readiness/liveness probes using appropriate health endpoints). Match required academic deliverables before adding optional infrastructure.
- Preserve the professor's required CI/CD stages, deployment targets and deliverables. Confirm unspecified requirements before expanding deployment scope. Keep changes isolated by feature to reduce conflicts between the two students.

The Laravel infrastructure source is `Dockerfile`, `compose.yaml`, `docker-start.sh`, `start.bat` and `config/`. It documents the existing database, local networking, persistent application/table storage and startup order. Reproduce the needed deployment outcome with the new stack.

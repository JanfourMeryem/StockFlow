# StockFlow

StockFlow est une application de gestion des stocks et des commandes. Le projet vise à mettre en place une chaîne CI/CD complète dans le cadre du module Industrialisation logicielle – DevOps.

## Fonctionnalités prévues

- Gestion des produits et des fournisseurs.
- Gestion des entrées et sorties de stock.
- Création et suivi des commandes.
- Alertes de stock faible.

Le projet contient actuellement le socle de l’application. Les fonctionnalités métier et les migrations de base de données restent à implémenter.

## Technologies

- Application Maven à module unique avec Java 21, Spring Boot, Thymeleaf et PostgreSQL.
- Outillage prévu pour le projet avec JUnit 5, Git et GitHub, GitHub Actions, Docker et Docker Compose, Kubernetes et Minikube.

## Compilation

Définissez `JAVA_HOME` sur un JDK 21 et utilisez le Maven Wrapper depuis la racine du projet.

Sous Windows (PowerShell)

```powershell
.\mvnw.cmd compile
```

Sous Linux ou macOS

```sh
./mvnw compile
```

## Lancement

Mettez à disposition une base PostgreSQL et configurez les variables d’environnement suivantes.

| Variable | Utilisation |
| --- | --- |
| `DB_URL` | URL JDBC. Valeur par défaut `jdbc:postgresql://localhost:5432/stockflow`. |
| `DB_USERNAME` | Nom d’utilisateur PostgreSQL. |
| `DB_PASSWORD` | Mot de passe PostgreSQL. |

Lancez l’application avec `./mvnw spring-boot:run` sous Linux ou macOS, ou `.\mvnw.cmd spring-boot:run` sous Windows. La configuration par défaut de Spring Security s’applique.

### PostgreSQL local avec Docker Compose

Copiez `.env.example` vers `.env` et renseignez `DB_PASSWORD`. PostgreSQL 16 écoute sur `127.0.0.1:55432` par défaut et conserve ses données dans le volume nommé `stockflow-local_postgres_data`. Si vous changez `DB_HOST_PORT` ou `DB_NAME`, adaptez aussi `DB_URL`.

Depuis la racine du projet, chargez les variables avant de démarrer Compose et Spring Boot. Cet exemple PowerShell suppose des valeurs sans guillemets dans `.env`.

```powershell
Get-Content .env | ForEach-Object {
    if ($_ -match '^([A-Z_][A-Z0-9_]*)=(.*)$') {
        [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2], 'Process')
    }
}
docker compose up -d --wait postgres
.\mvnw.cmd spring-boot:run
```

Sous Linux ou macOS, exportez `DB_URL`, `DB_USERNAME` et `DB_PASSWORD` dans le terminal, puis lancez `docker compose up -d --wait postgres` et `./mvnw spring-boot:run`.

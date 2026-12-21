# StockFlow

StockFlow est une application de gestion des stocks et des commandes. Le projet vise à mettre en place une chaîne CI/CD complète dans le cadre du module Industrialisation logicielle – DevOps.

## Fonctionnalités

- Catalogue des articles, catégories, fournisseurs et services avec recherche, filtres et imports CSV/XLSX.
- Entrées, sorties, ajustements, inventaire et historique des mouvements. Toute modification de stock passe par le journal des mouvements.
- Demandes internes avec approbation par le chef de service puis validation par le responsable stock.
- Commandes fournisseurs avec suivi du statut et saisie séparée des entrées de stock.
- Alertes de stock faible, notifications, rapports, exports, journal d’audit et administration des utilisateurs, rôles et permissions.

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
| `STOCKFLOW_BOOTSTRAP_ADMIN_EMAIL` | Courriel du premier super-administrateur. |
| `STOCKFLOW_BOOTSTRAP_ADMIN_PASSWORD` | Mot de passe initial du super-administrateur, de 12 caractères minimum et de 72 octets maximum. |

Renseignez les deux variables d’amorçage au premier démarrage pour créer le compte administrateur. Retirez le mot de passe d’amorçage de l’environnement après la création du compte. Conservez les secrets dans la configuration locale.

Lancez l’application avec `./mvnw spring-boot:run` sous Linux ou macOS, ou `.\mvnw.cmd spring-boot:run` sous Windows.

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

### Données de démonstration

Sur une base locale dédiée à la démonstration, définissez `STOCKFLOW_DEMO_ENABLED=true`, l’adresse de l’administrateur et `STOCKFLOW_DEMO_PASSWORD`. Choisissez un mot de passe de démonstration distinct du mot de passe administrateur, de 12 caractères minimum et de 72 octets maximum. Le catalogue fictif et les comptes sont créés une seule fois.

| Compte fictif | Rôle |
| --- | --- |
| `stock@example.invalid` | Responsable stock |
| `chef@example.invalid` | Chef de service |
| `employe@example.invalid` | Employé |

### API

Après connexion, Swagger UI est disponible à `/swagger-ui/index.html` et la définition OpenAPI à `/v3/api-docs`. Les clients HTTP peuvent utiliser Basic Auth. Pour les écritures, récupérez le jeton sur `GET /api/csrf`, conservez le cookie `XSRF-TOKEN` et transmettez le jeton dans l’en-tête `X-XSRF-TOKEN`.

`./mvnw verify` ou `.\mvnw.cmd verify` exécute les tests unitaires. Pour exécuter également les tests PostgreSQL, pointez les variables `DB_*` vers une base PostgreSQL vide dédiée aux tests, définissez `STOCKFLOW_POSTGRES_TEST=true` et relancez `verify`. Les tests d’intégration migrent cette base et y créent des données.

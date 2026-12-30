# StockFlow

StockFlow est une application de gestion des stocks et des commandes. Le projet vise à mettre en place une chaîne CI/CD complète dans le cadre du module Industrialisation logicielle – DevOps.

## Fonctionnalités

- Catalogue des articles, catégories, fournisseurs et services avec recherche, filtres et imports CSV/XLSX.
- Entrées, sorties, ajustements, inventaire et historique des mouvements. Toute modification de stock passe par le journal des mouvements.
- Demandes internes avec approbation par le chef de service puis validation par le responsable stock.
- Commandes fournisseurs avec suivi du statut et saisie séparée des entrées de stock.
- Alertes de stock faible, notifications, rapports, exports, journal d’audit et administration des utilisateurs, rôles et permissions.

## Technologies

Application Maven à module unique avec Java 21, Spring Boot, Spring Data JPA, PostgreSQL, Flyway, Spring Security, Thymeleaf et OpenAPI. Le projet utilise JUnit 5. GitHub Actions, Docker Compose et Kubernetes/Minikube relèvent des étapes d’industrialisation.

## Compilation

Définissez `JAVA_HOME` sur un JDK 21 et lancez le Maven Wrapper depuis la racine du projet.

```powershell
.\mvnw.cmd compile
```

Sous Linux ou macOS, utilisez `./mvnw compile`.

## Lancement

Créez une base PostgreSQL dédiée à StockFlow et attribuez-la à un utilisateur PostgreSQL dédié. Flyway applique les migrations au démarrage avec ce compte. Définissez les variables suivantes dans l’environnement du processus Spring Boot ou dans la configuration locale de l’IDE.

| Variable | Utilisation |
| --- | --- |
| `DB_URL` | URL JDBC. Valeur par défaut `jdbc:postgresql://localhost:5432/stockflow`. |
| `DB_USERNAME` | Nom d’utilisateur PostgreSQL. |
| `DB_PASSWORD` | Mot de passe PostgreSQL. |
| `STOCKFLOW_BOOTSTRAP_ADMIN_EMAIL` | Courriel du premier super-administrateur. |
| `STOCKFLOW_BOOTSTRAP_ADMIN_PASSWORD` | Mot de passe initial du super-administrateur, de 12 caractères minimum et de 72 octets maximum. |

Renseignez les deux variables d’amorçage au premier démarrage pour créer le compte administrateur. Retirez le mot de passe d’amorçage de l’environnement après la création du compte. Conservez les secrets dans la configuration locale.

```powershell
.\mvnw.cmd spring-boot:run
```

Sous Linux ou macOS, utilisez `./mvnw spring-boot:run`. Ouvrez `http://localhost:8080/login`. Le statut `UP` sur `http://localhost:8080/actuator/health` confirme le résultat des vérifications de santé, connexion PostgreSQL comprise.

### PostgreSQL local avec Docker Compose

Copiez `.env.example` vers `.env`. Renseignez un mot de passe PostgreSQL et le mot de passe du premier super-administrateur. Si vous modifiez DB_HOST_PORT ou DB_NAME, adaptez également DB_URL. Le service PostgreSQL 16 écoute sur `127.0.0.1:55432` par défaut et conserve ses données dans le volume nommé `stockflow-local_postgres_data`.

```powershell
docker compose up -d --wait postgres
Get-Content .env | ForEach-Object {
    if ($_ -match '^([A-Z_][A-Z0-9_]*)=(.*)$') {
        [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2], 'Process')
    }
}
.\mvnw.cmd spring-boot:run
```

Les valeurs de `.env` utilisées par cet exemple PowerShell sont écrites sans guillemets. Après la première connexion, le super-administrateur gère les comptes depuis **Administration → Utilisateurs**. Le redémarrage conserve les comptes et leurs mots de passe.

### Données de démonstration

Sur une base locale dédiée à la démonstration, définissez `STOCKFLOW_DEMO_ENABLED=true`, l’adresse de l’administrateur et `STOCKFLOW_DEMO_PASSWORD`. Choisissez un mot de passe de démonstration distinct du mot de passe administrateur, de 12 caractères minimum et de 72 octets maximum. Le catalogue fictif et les comptes sont créés une seule fois.

| Compte fictif | Rôle |
| --- | --- |
| `stock@example.invalid` | Responsable stock |
| `chef@example.invalid` | Chef de service |
| `employe@example.invalid` | Employé |

### API et tests

Après connexion, Swagger UI est disponible à `/swagger-ui/index.html` et la définition OpenAPI à `/v3/api-docs`. Les clients HTTP peuvent utiliser Basic Auth. Pour les écritures, récupérez le jeton sur `GET /api/csrf`, conservez le cookie `XSRF-TOKEN` et transmettez le jeton dans l’en-tête `X-XSRF-TOKEN`.

`./mvnw verify` ou `.\mvnw.cmd verify` exécute les tests unitaires. Pour exécuter également les tests PostgreSQL, pointez les variables `DB_*` vers une base PostgreSQL vide dédiée aux tests, définissez `STOCKFLOW_POSTGRES_TEST=true` et relancez `verify`. Les tests d’intégration migrent cette base et y créent des données.

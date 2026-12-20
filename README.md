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

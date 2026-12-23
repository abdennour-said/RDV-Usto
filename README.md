# RDV Usto — rendez-vous universitaires (Java Swing + MySQL)

Application qui permet aux étudiants de prendre rendez-vous avec les services de l'université (scolarité,
vie étudiante, stages…), et aux services de gérer leurs créneaux et leurs demandes.

![Prendre rendez-vous](docs/captures/reserver.jpg)

**Projet universitaire** – module Interface Homme-Machine (IHM), Licence 3 Informatique,
Ingénierie des Systèmes d'Information et du Logiciel (ISIL), USTO-MB, Oran.

**Réalisé par :** SAID Abdennour et OUAMARA Tahar

**Technologies :** Java 17, Swing (FlatLaf), MySQL, JDBC, Maven, JUnit 5, HTML / CSS / JavaScript

> Projet pédagogique : ce n'est pas un service officiel de l'université. Les comptes affichés sont des comptes de démonstration.

## Fonctionnalités

- **Étudiant :** réservation en 4 étapes, suivi et annulation des rendez-vous, notifications, justificatif PDF avec QR code, ajout au calendrier.
- **Responsable de service :** tableau de bord, disponibilités par semaine, traitement des demandes, statistiques.
- **Administrateur :** services, responsables, utilisateurs, rapports avec export CSV, journal d'audit.
- **Support :** demandes d'aide avec messagerie.
- **Assistant** conversationnel (nécessite une clé d'API, à fournir soi-même).
- **Version web** pour téléphone, mode sombre, et trois langues : français, anglais, arabe.

## Captures d'écran

| Mes rendez-vous | Espace responsable |
|---|---|
| ![Mes rendez-vous](docs/captures/mes-rendez-vous.jpg) | ![Espace responsable](docs/captures/responsable.jpg) |

| Rapports | Interface en arabe |
|---|---|
| ![Rapports](docs/captures/rapports.jpg) | ![Interface en arabe](docs/captures/arabe.jpg) |

| Mode sombre | Version téléphone |
|---|---|
| ![Mode sombre](docs/captures/mode-sombre.jpg) | <img src="docs/captures/mobile-accueil.jpg" width="220" alt="Accueil sur téléphone"> <img src="docs/captures/mobile-reserver.jpg" width="220" alt="Réservation sur téléphone"> |

## Lancer le projet

Prérequis : JDK 17 ou plus récent, Maven et MySQL 8.

1. Créer les tables vides : `mysql -u root -p < database/schema.sql`
2. Copier `db.properties.example` en `db.properties` et y mettre son mot de passe MySQL.
3. Compiler : `mvn package -DskipTests`
4. Lancer l'application (sous Windows, remplacer `:` par `;`) :

```
java -cp "target/classes:target/libs/*" com.mycompany.rdv.usto.RdvUsto
```

Version web : `java -cp "target/classes:target/libs/*" web.WebServer`

La base est livrée vide, sans service ni compte. Les autres scripts de `database/` montrent l'évolution
de la base ; ils ne sont pas nécessaires après `schema.sql`.

## Architecture

```
src/main/java/
├── ui/      Écrans Swing : étudiant, responsable, administrateur, support
├── web/     Serveur et API de la version téléphone
├── dao/     Accès à MySQL (requêtes préparées)
└── model/   Objets métier
```

Schéma de la base : [docs/ER_DIAGRAM.md](docs/ER_DIAGRAM.md)

## Tests

`mvn test` lance 69 tests (réservation, capacité, rappels, PDF, QR code, support…) sur une base séparée,
`rdv_usto_test`, copiée sur la structure de `rdv_usto`.

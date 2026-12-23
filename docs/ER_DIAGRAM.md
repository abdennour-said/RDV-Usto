# Base de données `rdv_usto` — diagrammes entité-association

Ce document décrit la base MySQL du portail de rendez-vous USTO-MB.
Il a été produit à partir de la **vraie structure de la base** (catalogue `information_schema`),
le 12/12/2026 : **21 tables** et **33 clés étrangères**.

Les images sont dans `docs/diagrams/` (PNG pour le rapport Word, SVG pour un zoom sans perte).

| Diagramme | Fichier | Contenu |
|---|---|---|
| 1. Prise de rendez-vous | `diagrams/er-1.png` | départements, services, créneaux, fermetures, jours fériés, utilisateurs, rendez-vous, évaluations, demandes, liste d'attente |
| 2. Communication et support | `diagrams/er-2.png` | annonces, notifications, FAQ, tickets et messages du support |
| 3. Sécurité et paramètres | `diagrams/er-3.png` | historique du compte, journal, appareils de confiance, clés Face ID, paramètres, identité visuelle |

Dans les diagrammes 2 et 3, `users`, `services`, `departments` et `requests` sont affichés en **version courte**
(seulement les colonnes utiles) : leur détail complet est dans le diagramme 1.

## Légende (notation « crow's foot »)

| Symbole | Sens |
|---|---|
| `‖` (deux traits) | exactement 1 |
| `o|` (rond + trait) | 0 ou 1 (la clé étrangère peut être vide) |
| `o<` (rond + patte d'oie) | 0 ou plusieurs |
| **PK** | clé primaire |
| **FK** | clé étrangère |
| **UK** | valeur unique (ex. e-mail, matricule, référence du RDV) |

## Les associations principales (en français)

| Association | Cardinalités | Explication |
|---|---|---|
| Département — Service | 1 département → 0..n services ; un service a 0..1 département | Un département regroupe plusieurs services |
| Service — Disponibilité | 1 service → 0..n créneaux | Les créneaux ouverts par le responsable du service |
| Service — Fermeture | 1 service → 0..n fermetures | Périodes où le service est fermé |
| Utilisateur — Rendez-vous | 1 étudiant → 0..n rendez-vous | Chaque RDV appartient à un seul étudiant |
| Service — Rendez-vous | 1 service → 0..n rendez-vous | Chaque RDV concerne un seul service |
| Rendez-vous — Évaluation | 1 rendez-vous → 0..1 évaluation | L'étudiant note un RDV terminé une seule fois (`appointment_id` est aussi la clé primaire) |
| Utilisateur — Demande | 1 étudiant → 0..n demandes | Demandes écrites envoyées à un service |
| Utilisateur — Liste d'attente | 1 étudiant → 0..n inscriptions | Attente d'un créneau qui se libère |
| Service — Utilisateur | 1 service → 0..n responsables ; un utilisateur a 0..1 service | Seuls les responsables sont rattachés à un service |
| Annonce — Notification | 1 annonce → 0..n notifications | Une annonce crée une notification par destinataire |
| Ticket — Message | 1 ticket → 0..n messages | Conversation entre l'étudiant et le support |
| Ticket — Demande / Service | 0..1 | Un ticket peut être transféré vers un service ou devenir une demande |
| Utilisateur — Appareil de confiance / Clé Face ID | 1 utilisateur → 0..n | Connexion sans mot de passe (Touch ID sur Mac, Face ID sur téléphone) |

`public_holidays`, `platform_settings` et `branding` sont des tables **indépendantes** (aucune clé étrangère) :
elles contiennent des réglages globaux.

## Schéma relationnel (MLD)

Notation : clé primaire <u>soulignée</u>, clé étrangère précédée de **#**.

### Prise de rendez-vous

- **departments** (<u>id</u>, name, description, active, created_at, name_ar, name_en, description_ar, description_en)
- **services** (<u>id</u>, name, description, duration_min, location, active, icon, booking_horizon_days, min_notice_hours, max_active_per_student, cancel_deadline_hours, auto_confirm, instructions, #department_id, name_ar, name_en, description_ar, description_en, location_ar, location_en)
- **availabilities** (<u>id</u>, #service_id, slot_date, start_time, end_time, capacity, blocked)
- **service_closures** (<u>id</u>, #service_id, start_date, end_date, reason, created_at)
- **public_holidays** (<u>day</u>, name)
- **users** (<u>id</u>, full_name, email, password_hash, role, active, #service_id, student_number, faculty, study_level, phone, personal_email, avatar, theme_mode, theme_accent, language, notify_bookings, notify_cancellations, notify_requests, failed_logins, locked_until, must_change_password, #department_id, guide_seen)
- **appointments** (<u>id</u>, reference, #student_id, #service_id, appt_date, start_time, duration_min, reason, notes, status, created_at, reminder_sent)
- **appointment_ratings** (<u>#appointment_id</u>, #student_id, #service_id, stars, comment, created_at)
- **requests** (<u>id</u>, #student_id, #service_id, subject, message, status, created_at, response)
- **waiting_list** (<u>id</u>, #student_id, #service_id, wish_date, status, created_at, notified_at)

### Communication et support

- **announcements** (<u>id</u>, #author_id, #service_id, audience, #audience_service_id, title, body, important, recipients, created_at, #audience_department_id)
- **notifications** (<u>id</u>, #user_id, kind, message, target, #announcement_id, created_at, read_at, detail)
- **faqs** (<u>id</u>, #service_id, question, answer, position, published, updated_at, #updated_by)
- **support_tickets** (<u>id</u>, #student_id, subject, category, status, #assigned_to, from_assistant, transcript, created_at, updated_at, resolved_at, consent, #transferred_service_id, #transferred_request_id)
- **support_messages** (<u>id</u>, #ticket_id, #author_id, body, created_at, internal)

### Sécurité et paramètres

- **account_events** (<u>id</u>, #user_id, kind, #actor_id, detail, created_at)
- **audit_log** (<u>id</u>, #user_id, action, created_at)
- **trusted_devices** (<u>id</u>, #user_id, device_name, token_hash, created_at, last_used_at, revoked_at)
- **web_passkeys** (<u>credential_id</u>, #user_id, public_key, sign_count, device, created_at, last_used_at)
- **platform_settings** (<u>name</u>, value)
- **branding** (<u>id</u>, short_name, full_name, full_name_ar, full_name_en, logo, updated_at)

## Choix de conception à expliquer à l'oral

- **Une seule table `users`** pour les 5 rôles (étudiant, responsable de service, responsable de département, agent du support, administrateur) avec une colonne `role` : plus simple que 5 tables, et un compte change de rôle sans copie de données.
- **Mots de passe jamais stockés en clair** : `password_hash` (haché avec BCrypt), `token_hash` pour les appareils de confiance, et seulement la **clé publique** pour Face ID.
- **Colonnes `_ar` / `_en`** dans `services` et `departments` : l'interface est trilingue (français, anglais, arabe).
- **Règles par service** (`min_notice_hours`, `cancel_deadline_hours`, `max_active_per_student`, `auto_confirm`) : chaque service fixe ses propres règles de réservation.
- **`reference` unique** dans `appointments` : c'est le numéro imprimé sur le justificatif PDF et dans le QR code.

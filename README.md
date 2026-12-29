# ChronoLock Engine

An anti-paper-leak secure exam distribution backend built with **Java 23**, **Spring Boot 4.1.2**, **Spring Security (JWT)**, **MySQL**, and **Apache PDFBox**.

Exam papers are encrypted at rest with **AES-256-GCM**, locked behind a scheduled release timestamp, and decrypted + forensically watermarked **strictly in RAM** with the requesting center's verified ID. Every stamped page is rasterized (flattened) in memory so the watermark cannot be stripped as a separate PDF layer.

## Architecture & Security Highlights
- **AES-256-GCM Encryption at Rest** — Uploaded PDFs are encrypted immediately in RAM and stored as `.enc` files; raw PDFs never touch disk.
- **Time-Locked Release & Anti-Probing** — Unlock requests before `scheduledUnlockTime` or for missing paper codes return the same `403 Forbidden` response so callers cannot probe which paper codes exist, while internal audit logs record the actual outcome.
- **Stateless JWT & RBAC** — Role-based access control (`ADMIN` vs `CENTER`) backed by MySQL (`users` table) with BCrypt password hashing. On every authenticated request, `JwtAuthFilter` verifies the user is still active in MySQL and reads `role` and `centerId` from that database record (deactivated users lose access immediately).
- **Login Brute-Force Protection** — Failed logins are rate-limited per username in memory: **5 failures within 15 minutes** trigger a **15-minute lockout** (`429 Too Many Requests`). State is per-instance and resets when the application restarts.
- **CORS Restricted by Default** — Cross-origin requests to `/api/**` are disallowed by default because the frontend is served by this same app. Set `CHRONOLOCK_CORS_ALLOWED_ORIGINS` only if an external origin needs access.
- **In-RAM Forensic Watermarking & Page Flattening** — Every page is stamped with `paperCode`, `centerId`, and unlock timestamp, then rasterized at 150 DPI in memory so the watermark is fused into the page pixels.
- **Append-Only Audit Trail (App-Level)** — Every `UPLOAD` and `UNLOCK` attempt (`SUCCESS`, `DENIED`, `FAILED`) is recorded in MySQL (`audit_logs`), including unexpected runtime failures during unlock. Because JPA/the database schema itself does not block updates or deletes, restrict the application's MySQL account to `INSERT` and `SELECT` only on `audit_logs` (no `UPDATE` or `DELETE` privileges).
- **DTO Isolation** — Responses use `ExamPaperResponse` records so internal file paths (`encryptedFilePath`) are never exposed.

## API Overview

| Method | Endpoint | Access | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/auth/login` | Public | Authenticate user (case-insensitive username) and receive signed JWT |
| `POST` | `/api/exams/upload` | `ADMIN` | Upload, AES-256-GCM encrypt, and schedule an exam PDF |
| `POST` | `/api/exams/unlock/{paperCode}` | `CENTER`, `ADMIN` | Time-check, decrypt, watermark, flatten in RAM, and stream PDF |
| `GET` | `/api/audit-logs` | `ADMIN` | Fetch the 50 most recent audit log entries |
| `POST` | `/api/admin/users` | `ADMIN` | Register a new `CENTER` or `ADMIN` account |
| `GET` | `/api/admin/users` | `ADMIN` | List all registered accounts (passwords omitted) |

## Quick Start

### 1. Prerequisites
- Java 23+ & Maven
- MySQL 8+ with a database named `chronolock_db`

### 2. Configure Secrets & Environment Variables
Copy `src/main/resources/application.properties.example` to `src/main/resources/application.properties`, then set these environment variables in your OS or IntelliJ Run Configuration:

| Variable | Description | Default |
| :--- | :--- | :--- |
| `CHRONOLOCK_DB_URL` | MySQL JDBC URL | `jdbc:mysql://localhost:3306/chronolock_db` |
| `CHRONOLOCK_DB_USER` | MySQL username | `root` |
| `CHRONOLOCK_DB_PASSWORD` | MySQL password | *(required)* |
| `CHRONOLOCK_JPA_DDL_AUTO` | Hibernate `ddl-auto` mode (`update` is **for development only**; keep `validate` in production) | `validate` |
| `CHRONOLOCK_CRYPTO_SECRET_KEY` | Base64-encoded 32-byte AES-256 key | *(required)* |
| `CHRONOLOCK_JWT_SECRET` | HS256 signing key (min 32 chars) | *(required)* |
| `CHRONOLOCK_JWT_EXPIRATION_MS` | JWT lifetime in milliseconds | `3600000` |
| `CHRONOLOCK_STORAGE_DIR` | Directory for `.enc` vault files | `C:/ChronoLock/Vault` |
| `CHRONOLOCK_MAX_UPLOAD_SIZE` | Maximum multipart file and request size | `25MB` |
| `CHRONOLOCK_CORS_ALLOWED_ORIGINS` | Comma-separated list of allowed CORS origins (empty blocks cross-origin requests) | *(empty)* |
| `CHRONOLOCK_SEED_ENABLED` | Set to `true` to seed starter `admin` and `pune01` accounts on startup | `false` |
| `CHRONOLOCK_SEED_ADMIN_PASSWORD` | Password for seeded `admin` account (no default; must be non-blank when seeding is enabled) | *(none)* |
| `CHRONOLOCK_SEED_CENTER_PASSWORD` | Password for seeded `pune01` account (no default; must be non-blank when seeding is enabled) | *(none)* |

> **Database hardening recommendation:** In production, grant the application MySQL user only `INSERT` and `SELECT` on `audit_logs` so existing audit records cannot be modified or deleted by the application.

### 3. Run
```bash
mvn spring-boot:run
```

### Rotating the encryption key
- The AES-256-GCM encryption key is **required at startup** via `CHRONOLOCK_CRYPTO_SECRET_KEY` (there is no default value).
- Changing the key makes **all existing `.enc` vault files unreadable** (decryption will fail the GCM integrity check). Before switching keys in production, plan to either re-upload the exam papers under the new key or decrypt and re-encrypt the existing `.enc` files offline with the new key.
- The previous hardcoded encryption key remains in git history and **must be treated as compromised** — do not reuse it, and rotate it on every environment.
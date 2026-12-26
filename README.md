# ChronoLock Engine

An anti-paper-leak secure exam distribution backend built with **Java 23**, **Spring Boot 3.4.2**, **Spring Security (JWT)**, **MySQL**, and **Apache PDFBox**.

Exam papers are encrypted at rest with **AES-256**, locked behind a scheduled release timestamp, and decrypted + forensically watermarked **strictly in RAM** with the requesting center's JWT-verified ID. Every stamped page is rasterized (flattened) in memory so the watermark cannot be stripped as a separate PDF layer.

## Architecture & Security Highlights
- **AES-256 Encryption at Rest** — Uploaded PDFs are encrypted immediately in RAM and stored as `.enc` files; raw PDFs never touch disk.
- **Time-Locked Release** — Unlock requests before `scheduledUnlockTime` are rejected (`403 Forbidden`) and logged.
- **Stateless JWT & RBAC** — Role-based access control (`ADMIN` vs `CENTER`) backed by MySQL (`users` table) with BCrypt password hashing. Center IDs are read exclusively from verified JWT claims to prevent spoofing.
- **In-RAM Forensic Watermarking & Page Flattening** — Every page is stamped with `paperCode`, `centerId`, and unlock timestamp, then rasterized at 150 DPI in memory so the watermark is fused into the page pixels.
- **Immutable Audit Trail** — Every `UPLOAD` and `UNLOCK` attempt (`SUCCESS`, `DENIED`, `FAILED`) is recorded in MySQL (`audit_logs`).
- **DTO Isolation** — Responses use `ExamPaperResponse` records so internal file paths (`encryptedFilePath`) are never exposed.

## API Overview

| Method | Endpoint | Access | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/auth/login` | Public | Authenticate user and receive signed JWT |
| `POST` | `/api/exams/upload` | `ADMIN` | Upload, AES-256 encrypt, and schedule an exam PDF |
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
| `CHRONOLOCK_CRYPTO_SECRET_KEY` | Base64-encoded AES-256 key | *(required)* |
| `CHRONOLOCK_JWT_SECRET` | HS256 signing key (min 32 chars) | *(required)* |
| `CHRONOLOCK_STORAGE_DIR` | Directory for `.enc` vault files | `C:/ChronoLock/Vault` |

### 3. Run
```bash
mvn spring-boot:run
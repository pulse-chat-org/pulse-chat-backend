# Pulse Chat — Backend (Spring Boot)

REST API for the Pulse Chat mobile apps. It handles Firebase-authenticated users, contacts, direct conversations, messages with delivery and read receipts, and avatar images stored in S3 and served through CloudFront. Devices get realtime updates as Firebase Cloud Messaging (FCM) pushes, sent from a database outbox.

## Features

- **Auth endpoints that call Firebase Auth for you**: register, log in with a username and password, refresh, and log out (revokes Firebase refresh tokens). Every other `/api` endpoint needs a Firebase ID token.
- **Private access mode**: an allowlist of Firebase UIDs. When it is on, public registration is also closed.
- **User profiles**: view your own profile or another user's public profile. Update your name and phone number, and upload an avatar (JPEG/PNG/WebP). The server generates thumbnails for it.
- **Presence**: devices send a heartbeat. A user counts as online if seen in the last 90 seconds. You can look up presence for up to 50 users in one request.
- **Contacts**: add contacts by user IDs, set an alias, delete, list with cursor pagination, search, look up the relationship with a user, and get recommendations.
- **Direct (1:1) conversations**: get or create a conversation from a contact, list with cursor pagination, and search. The schema has a `GROUP` type, but no endpoint exposes groups.
- **Messages**: send (idempotent through `clientMessageId`), reply, edit, and soft-delete. Messages are versioned. History is paginated in both directions.
- **Receipts**: mark one message delivered, mark read up to a message, and catch up on all pending deliveries.
- **Push/realtime events**: message created, updated, deleted, delivered, and read events go to FCM through a transactional outbox with retries and backoff.
- **Media protection**: per-minute upload rate limits, daily upload quotas, per-user and global storage quotas backed by a database ledger, background cleanup of orphaned objects, and optional CloudFront signed URLs.
- **OpenAPI**: springdoc is configured with a bearer-token security scheme.

## Tech Stack

| Area | Technology | Purpose |
|---|---|---|
| Language/runtime | Java 25 (`java.version` in `pom.xml`) | Eclipse Temurin 25 JDK for the build, JRE for runtime (see `Dockerfile`) |
| Framework | Spring Boot 4.1.1 (parent POM) | Application framework |
| Web | `spring-boot-starter-webmvc` | REST controllers on embedded Tomcat |
| Validation | `spring-boot-starter-validation` | Bean Validation on request DTOs and `S3Properties` |
| Persistence | `spring-boot-starter-data-jpa`, PostgreSQL JDBC driver | JPA entities and Spring Data repositories |
| Migrations | `spring-boot-starter-flyway`, `flyway-database-postgresql` | Versioned SQL migrations |
| Auth and push | `firebase-admin` 9.1.1 | ID token verification, user creation, FCM sending |
| Storage/CDN | AWS SDK v2 (BOM 2.48.0): `s3`, `cloudfront` | Avatar uploads and deletes; CloudFront signed URLs |
| Images | `thumbnailator` 0.4.20, TwelveMonkeys `imageio-webp` 3.12.0 | Avatar thumbnails and WebP decoding |
| API docs | `springdoc-openapi-starter-webmvc-ui` 2.1.0 | OpenAPI / Swagger UI |
| Boilerplate | Lombok | Annotation processing |
| Other | Guava 32.1.2-jre (version override), H2 (runtime scope), `java-dotenv` 5.2.2 | Declared in `pom.xml`. The default configuration uses PostgreSQL and loads `.env` through `spring.config.import` |
| Tests | `spring-boot-starter-*-test` (JUnit 5, Mockito, AssertJ) | Unit tests and Spring context tests |
| Staging infrastructure | Docker Compose, `postgres:17-bookworm`, `caddy:2-alpine` | Database, backend container, HTTPS reverse proxy |

## Related Repositories

All three repositories are private and belong to the same GitHub organization.

| Repository | Description |
|---|---|
| [pulse-chat-backend](https://github.com/pulse-chat-org/pulse-chat-backend) | This repo: Spring Boot REST API |
| [PulseChatApp](https://github.com/pulse-chat-org/PulseChatApp) | React Native mobile app |
| [PulseChatIOS](https://github.com/pulse-chat-org/PulseChatIOS) | Native iOS app |

## Project Structure

```text
pulse-chat-backend/
├── pom.xml                         Maven build (Spring Boot 4.1.1, Java 25)
├── mvnw, mvnw.cmd, .mvn/wrapper/   Maven wrapper
├── Dockerfile                      Two-stage build: JDK 25 builds the JAR, JRE 25 runs it as non-root user "app"
├── .dockerignore                   Allowlists build inputs; excludes env files, credentials, local/, staging/
├── compose.staging.yaml            Staging stack: PostgreSQL 17 + backend
├── compose.server.yaml             Server override: limits, restart policy, prebuilt image, Caddy
├── Caddyfile                       HTTPS reverse proxy to backend:8080
├── scripts/
│   ├── create-db.sh                Creates the local "pulse_chat" database
│   └── backup-staging-db.sh        Verified pg_dump of the staging database, 7-day retention
├── deploy/
│   ├── pulse-chat-backup.service   systemd oneshot unit that runs the backup script
│   └── pulse-chat-backup.timer     Daily trigger at 03:00 Asia/Ho_Chi_Minh
└── src/
    ├── main/java/com/example/chat/
    │   ├── PulseChatBackendApplication.java
    │   ├── config/                 Firebase, S3, OpenAPI + auth filter registration, outbox executor/scheduling
    │   ├── constants/              Named constants: config keys, error codes, limits, event names
    │   ├── controller/             REST controllers + media quota error handler
    │   ├── dto/                    Request/response records
    │   ├── model/                  JPA entities and enums
    │   ├── notification/           Push gateway interface + FCM implementation
    │   ├── repository/             Spring Data JPA repositories and projections
    │   ├── security/               Firebase ID token filter, private-access allowlist
    │   └── service/                Business logic, S3/CloudFront, quotas, outbox processing
    ├── main/resources/
    │   ├── application.properties  Shared configuration with ${ENV_VAR} placeholders
    │   └── db/migration/           Flyway migrations V1–V14
    └── test/
        ├── java/com/example/chat/  Context-load test + service tests
        └── resources/mockito-extensions/  Mockito mock-maker configuration
```

Not in Git (git-ignored): `.env`, `.env.staging`, `local/`, `staging/`.

## Architecture

### Layers

| Layer | Package | Responsibility |
|---|---|---|
| Security filter | `security` | `FirebaseAuthFilter` (a plain servlet filter registered for `/api/*`; Spring Security is not used) and `PrivateAccessPolicy` |
| Controllers | `controller` | HTTP mapping and validation. They read the caller's UID from the `firebaseUid` request attribute |
| Services | `service` | Transactions, business rules, S3/CloudFront, quotas, outbox |
| Repositories | `repository` | Spring Data JPA, including native queries (for example, `FOR UPDATE SKIP LOCKED` outbox claiming) |
| Model / DTO | `model`, `dto` | JPA entities and enums; Java records for requests and responses |
| Notification | `notification` | `PushNotificationGateway` interface, implemented by `FirebasePushNotificationGateway` |

### Overview

```mermaid
flowchart LR
    App["Mobile apps"] -->|"HTTPS REST + Bearer Firebase ID token"| Caddy["Caddy (staging only)"]
    Caddy -->|"reverse_proxy backend:8080"| API["Spring Boot backend"]
    API --> DB[("PostgreSQL")]
    API -->|"verify ID token, Auth REST"| FBA["Firebase Auth"]
    API -->|"PutObject / DeleteObject"| S3[("S3 bucket")]
    API -->|"outbox worker"| FCM["Firebase Cloud Messaging"]
    FCM --> App
    App -->|"GET avatar URL"| CF["CloudFront"]
    CF --> S3
```

Locally there is no Caddy: clients call `http://<laptop-ip>:8080` directly (the server binds `0.0.0.0:8080`).

### Authentication

1. The client gets a Firebase ID token. The usual way is `POST /api/admin/auth/login` with `username` and `password`. The backend looks up the user's email and calls the Firebase Auth REST API (`signInWithPassword`) with `FIREBASE_WEB_API_KEY`. It returns `idToken`, `refreshToken`, `expiresIn` and the user. `register` creates the Firebase user and the local `users` row together. `refresh` exchanges a refresh token through the Secure Token API.
2. Every `/api/*` request except `/api/admin/auth/*` needs `Authorization: Bearer <idToken>`. The filter calls `verifyIdToken(token, checkRevoked = true)` and stores the UID as a request attribute. A missing token returns `401 NO_TOKEN`; an invalid token returns `401 INVALID_TOKEN`.
3. When `PRIVATE_ACCESS_ENABLED=true`, a UID that is not in `ALLOWED_FIREBASE_UIDS` gets `403 PRIVATE_ACCESS_DENIED`, and `/api/admin/auth/register` returns `403 REGISTRATION_CLOSED`. The outbox worker also skips pushes to recipients who are not on the list.
4. Most endpoints need a matching row in `users`; without one they return 404.

### Realtime and push

The code has no WebSocket, STOMP or SSE endpoint. Realtime delivery works through FCM:

1. Message create, edit and delete, delivered receipts, and read receipts write one `notification_outbox` row per recipient, in the same transaction as the change. The event types are `MESSAGE_CREATED`, `MESSAGE_UPDATED`, `MESSAGE_DELETED`, `MESSAGE_DELIVERED` and `MESSAGE_READ`.
2. The payload includes a message snapshot (`hasSnapshot=true`) when the content is at most 2,500 bytes. Otherwise the client fetches the message over REST.
3. `NotificationOutboxProcessor` runs only when `NOTIFICATION_OUTBOX_ENABLED=true`:
   - Every second it claims up to 50 events with `FOR UPDATE SKIP LOCKED`, under a 60-second lease.
   - Events for the same recipient go out in order.
   - It sends to every enabled device token of the recipient through a worker pool (8 threads by default).
   - Failed sends retry with exponential backoff: base 10 seconds, 5 attempts maximum.
   - Final states are `SENT`, `RETRY`, `FAILED` or `SKIPPED`. Tokens that FCM reports as invalid disable the device.
4. FCM message shape:
   - `MESSAGE_CREATED` on iOS: a visible alert (title is the sender name, body is the content truncated to 160 characters).
   - `MESSAGE_CREATED` on Android: a high-priority data message.
   - All other events: data only (high priority on Android, background `content-available` on iOS).
5. Clients catch up over REST with message pagination (`newer=true`) and `POST /api/messages/deliveries/catch-up`. Presence comes from `POST /api/devices/{appInstanceId}/presence` heartbeats.

### Media (S3 and CloudFront)

- **Upload**: the only upload is the avatar, sent as `PATCH /api/users/me` with `multipart/form-data` and an `avatar` part. Message attachments are not implemented: messages store text `content`, although the `messageType` enum includes `IMAGE` and `FILE`.
- **Upload pipeline**:
  1. Check the upload switch, the per-minute rate limit and the file itself (≤ 5 MB, JPEG/PNG/WebP, ≤ 16 million pixels).
  2. Reserve the daily quota.
  3. Generate PNG thumbnails at 320 px and 160 px.
  4. Reserve the storage quota.
  5. Upload three objects to `users/avatar/v2/<userId>/<uuid>.<ext>` (plus `.profile.png` and `.small.png`) with immutable cache headers.
  6. Swap the user's avatar key in a transaction, then delete the old avatar.
- **Download**: the database stores only the object key. Each response builds the URL from `AWS_CDN_BASE_URL` and the key. With `MEDIA_SIGNED_URLS_ENABLED=true` it returns a CloudFront signed URL instead:
  - v2 avatars use a custom policy with a `<url>*` resource pattern, so one signature covers the original and its thumbnails. Other keys use a canned policy.
  - The outbox re-signs sender avatar URLs when it sends a push.
- **Quota errors**: `429` with an error code such as `MEDIA_USER_UPLOAD_RATE_LIMIT`. Rate-limit responses also carry `Retry-After`.
- **IAM permissions the code uses**: `s3:PutObject` and `s3:DeleteObject`. When the storage quota is enabled it also needs `s3:ListBucket` and `s3:GetBucketVersioning`.

### Database

PostgreSQL with Flyway migrations. Main tables:

- `users`, `devices`, `contacts`
- `conversations`, `conversation_participants`, `messages`, message receipts
- `notification_outbox`
- Media quota tables: `media_upload_quota_usage`, `media_upload_rate_usage`, `media_storage_usage`, `media_storage_objects`

## API Overview

Base URL:

- Local: `http://localhost:8080`
- Staging: `https://<your-domain>`

All endpoints except `/api/admin/auth/*` need `Authorization: Bearer <Firebase ID token>`.

**`AdminAuthController`** — `/api/admin/auth` (no token required)

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/admin/auth/register` | Create the Firebase user and local user (`email`, `password`, `username`, `firstName`, `lastName`); returns tokens, or a custom token as a fallback |
| POST | `/api/admin/auth/login` | Log in with `username` + `password`; returns `idToken`, `refreshToken`, `expiresIn`, `user` |
| POST | `/api/admin/auth/refresh` | Exchange a `refreshToken` for new tokens |
| POST | `/api/admin/auth/logout` | Revoke refresh tokens (Bearer ID token header or `refreshToken` in the body) |

**`UserController`** — `/api/users`

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/users/me` | Current user's profile (with avatar URL) |
| PATCH | `/api/users/me` | Update `firstName`, `lastName`, `phoneNumber`, `avatar` (multipart/form-data) |
| GET | `/api/users/presence` | Presence for 1–50 users (`userIds` query parameter) |
| GET | `/api/users/{userId}` | Public profile + presence |

**`ContactController`** — `/api/contacts`

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/contacts/recommendations` | Suggested users |
| GET | `/api/contacts` | Cursor page (`cursor`, `size`, `newer`) |
| GET | `/api/contacts/relationship/{userId}` | Relationship with a user |
| GET | `/api/contacts/search` | Search (`q`, `page`, `size`) |
| GET | `/api/contacts/{id}` | Contact details |
| POST | `/api/contacts` | Add contacts (`{"userIds": [...]}`) |
| PUT | `/api/contacts/{id}` | Update `alias` |
| DELETE | `/api/contacts/{id}` | Delete contact |

**`ConversationController`** — `/api/conversations`

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/conversations/search` | Search (`q`, `page`, `size`) |
| GET | `/api/conversations` | Cursor page (`cursor`, `size`, `newer`) |
| GET | `/api/conversations/{conversationId}` | Conversation details |
| POST | `/api/conversations/direct/{contactId}` | Get or create the direct conversation for a contact |
| GET | `/api/conversations/{conversationId}/messages` | Message page (`cursor`, `size` default 30 / max 100, `newer`) |
| POST | `/api/conversations/{conversationId}/messages` | Send (`clientMessageId`, `content`, optional `messageType`, `replyToMessageId`) |
| POST | `/api/conversations/{conversationId}/read` | Mark read up to `messageId` at `version` |

**`MessageController`** — `/api/messages`

| Method | Path | Purpose |
|---|---|---|
| PATCH | `/api/messages/{messageId}` | Edit own message |
| DELETE | `/api/messages/{messageId}` | Soft-delete own message |
| POST | `/api/messages/{messageId}/delivered` | Mark delivered (`version`) |
| POST | `/api/messages/deliveries/catch-up` | Mark all pending deliveries for the caller |

**`DeviceController`** — `/api/devices`

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/devices` | Register or refresh a device (`appInstanceId`, `deviceName`, `platform` `ANDROID`/`IOS`, `fcmToken`) |
| DELETE | `/api/devices/{deviceId}` | Disable a device and clear its FCM token |
| POST | `/api/devices/{appInstanceId}/presence` | Presence heartbeat |

Springdoc is on the classpath, and `OpenApiConfig` sets up a bearer scheme. Springdoc's default UI path is `/swagger-ui/index.html` (outside `/api`, so the auth filter does not apply). This README has not verified that path against Spring Boot 4.1.

## Getting Started

### Prerequisites

| Where | Requirement |
|---|---|
| Developer laptop | JDK 25. The Maven wrapper downloads Maven itself |
| Developer laptop | PostgreSQL on `localhost:5432` with a `postgres` user, plus the `psql` and `createdb` clients for `scripts/create-db.sh`. Staging runs PostgreSQL 17, so use 17 locally to match |
| Developer laptop | Docker with Buildx, only needed to build the staging image |
| Staging server | Linux amd64 host (`compose.server.yaml` sets `platform: linux/amd64`; its limits target a 2 GiB server) |
| Staging server | Docker Engine with a Compose v2 plugin that supports the `!reset` YAML tag (2.24.4 or newer) |
| Staging server | A DNS record for `<your-domain>` pointing at the server, with ports 80 and 443 reachable |

### Configuration

Both environments use the same configuration names. Values, credentials and resources differ: each environment has its own Firebase project, S3 bucket, CloudFront distribution and key pair, IAM credentials and database.

| | Local | Staging |
|---|---|---|
| Env file (repo root) | `.env` | `.env.staging` |
| Parsed by | Spring Boot, through `spring.config.import=optional:file:./.env[.properties]`. The file is read as Java `.properties`, so write `KEY=value` with no quotes and no `export` | Docker Compose: `--env-file` fills the `${...}` values in the compose files, and `env_file:` injects the variables into the backend container |
| Credential files | `local/` on the developer laptop | `staging/` (kept on the laptop, copied to the staging server) |
| Database | `pulse_chat` on `localhost:5432`, user `postgres` (hard-coded in `application.properties`) | `pulse_chat_staging` in the `db` container, app role `pulse_chat_staging_app` (set in `compose.staging.yaml`) |
| Schema handling | `ddl-auto=update`; Flyway `baseline-on-migrate=true` at version 2 | `ddl-auto=validate`; Flyway baseline-on-migrate disabled |

All of these files are git-ignored and kept out of the Docker build context by `.dockerignore`. Start from the tracked template `.env.example` at the repo root, then fill in the values using the tables below:

```bash
cp .env.example .env            # developer laptop (local)
cp .env.example .env.staging    # staging; then copy .env.staging to the staging server
```

The template leaves secrets, credential file paths and required values empty, and sets every other optional variable to its default in code. Its first block (`DB_ADMIN_PASSWORD`, `SERVER_DOMAIN`, `BACKEND_IMAGE`) is used only by Docker Compose on staging; the app ignores it locally. Fill in `GOOGLE_APPLICATION_CREDENTIALS` and `MEDIA_SIGNED_URL_PRIVATE_KEY_FILE` with the paths from the table below; an empty `GOOGLE_APPLICATION_CREDENTIALS` overrides the built-in default.

**Application variables**: set them in `.env` (local) and in `.env.staging` (staging).

| Variable | Default in code | Purpose | Environment notes |
|---|---|---|---|
| `DB_PASSWORD` | none (required) | Datasource password | Local: password of your `postgres` user. Staging: password of `pulse_chat_staging_app` |
| `GOOGLE_APPLICATION_CREDENTIALS` | `file:./local/service-account.json` | Firebase Admin service-account JSON. Accepts a plain path, `file:` or `classpath:` | Local: the default works when you start from the repo root. Staging: `./staging/service-account.json`, which resolves to the mount at `/app/staging/service-account.json` |
| `FIREBASE_WEB_API_KEY` | none | Web API key for the Firebase Auth REST calls in `/api/admin/auth/*` | Required for login and refresh. Without it, register returns a custom token. Use the key of each environment's own Firebase project (Firebase console → Project settings → General) |
| `AWS_REGION` | none (required) | S3 region | |
| `AWS_S3_BUCKET` | none (required) | Media bucket | One bucket per environment |
| `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` | none (required) | Static IAM credentials for S3 | One workload IAM user per environment |
| `AWS_CDN_BASE_URL` | none (required) | CloudFront base URL for object keys | Must be `https://` when signing is enabled |
| `MEDIA_SIGNED_URLS_ENABLED` | `false` | Return CloudFront signed URLs | |
| `MEDIA_SIGNED_URL_KEY_ID` | empty | CloudFront **public key ID** (not the key group ID) | Different per environment |
| `MEDIA_SIGNED_URL_PRIVATE_KEY_FILE` | empty | RSA 2048 private key PEM | Local: `./local/cloudfront-signing-private.pem`. Staging: `./staging/cloudfront-signing-private.pem` |
| `MEDIA_SIGNED_URL_TTL_SECONDS` | `3600` | Signed URL lifetime (60–86400) | |
| `NOTIFICATION_OUTBOX_ENABLED` | `false` | Start the FCM outbox worker | When off, no pushes are sent and outbox rows stay pending |
| `PRIVATE_ACCESS_ENABLED` | `false` | Enforce the UID allowlist and close registration | |
| `ALLOWED_FIREBASE_UIDS` | empty | Comma-separated Firebase UIDs (not emails) | UIDs come from each environment's own Firebase project |

**Media limit variables**: same files. The defaults come from the classes under `constants/`.

| Variable | Default | Purpose |
|---|---|---|
| `MEDIA_UPLOAD_ENABLED` | `true` | Allow avatar uploads (`403` when off) |
| `MEDIA_UPLOAD_RATE_LIMIT_ENABLED` | `true` | Per-minute limiter (60-second window) |
| `MEDIA_UPLOAD_USER_PER_MINUTE_LIMIT` / `MEDIA_UPLOAD_GLOBAL_PER_MINUTE_LIMIT` | `5` / `20` | Uploads per minute, per user / for the whole environment |
| `MEDIA_UPLOAD_QUOTA_ENABLED` | `false` | Daily upload count quota (days are in UTC) |
| `MEDIA_UPLOAD_USER_DAILY_LIMIT` / `MEDIA_UPLOAD_GLOBAL_DAILY_LIMIT` | `20` / `100` | Uploads per day, per user / for the whole environment |
| `MEDIA_STORAGE_QUOTA_ENABLED` | `false` | Byte quota backed by the `media_storage_*` ledger |
| `MEDIA_STORAGE_INITIALIZE` | `false` | One-time ledger bootstrap at startup (see below) |
| `MEDIA_STORAGE_USER_LIMIT_BYTES` / `MEDIA_STORAGE_GLOBAL_LIMIT_BYTES` | `20971520` / `209715200` | 20 MiB per user / 200 MiB for the whole environment |
| `MEDIA_STORAGE_CLEANUP_ENABLED` | `false` | Background deletion of pending-delete and orphaned objects |
| `MEDIA_STORAGE_CLEANUP_DELAY_MS`, `MEDIA_STORAGE_CLEANUP_BATCH_SIZE`, `MEDIA_STORAGE_CLEANUP_MAX_ATTEMPTS`, `MEDIA_STORAGE_ORPHAN_GRACE_SECONDS` | `60000`, `20`, `5`, `900` | Cleanup tuning |

**Compose-only variables (staging only)**: set them in `.env.staging`. They exist only for Docker Compose interpolation, and local development does not use Compose.

| Variable | Default | Purpose |
|---|---|---|
| `DB_ADMIN_PASSWORD` | required | Password of the `postgres` superuser in the `db` container. The Postgres image applies it only when it first initializes an empty data volume |
| `SERVER_DOMAIN` | required | Hostname Caddy serves and requests a TLS certificate for, such as `<your-domain>` (no scheme, no path) |
| `BACKEND_IMAGE` | `pulse-chat-backend:staging-001` | Backend image tag to run; the image must already be loaded on the server |

`compose.staging.yaml` also overrides some settings for the backend container: datasource URL and user, `ddl-auto=validate`, SQL logging off, Flyway baseline off. `compose.server.yaml` adds JVM heap flags, a Hikari pool size of 5 and Tomcat thread limits.

**Credential files.** Each environment has its own copy, and both directories are git-ignored and excluded from Docker builds.

| File | Local (developer laptop) | Staging | How to obtain |
|---|---|---|---|
| Firebase Admin service account | `local/service-account.json` | `staging/service-account.json`, mounted read-only at `/app/staging/service-account.json` | Firebase console → Project settings → Service accounts → Generate new private key (in that environment's Firebase project) |
| CloudFront signing private key (RSA 2048 PEM) | `local/cloudfront-signing-private.pem`. Read only when `MEDIA_SIGNED_URLS_ENABLED=true` | `staging/cloudfront-signing-private.pem`, mounted read-only at `/app/staging/cloudfront-signing-private.pem`. It **must exist even when signing is off**, because the bind mount uses `create_host_path: false` | Generate a key pair, for example `openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out cloudfront-signing-private.pem`, then `openssl pkey -in cloudfront-signing-private.pem -pubout -out cloudfront-signing-public.pem`. Upload the public key in CloudFront → Public keys, add it to the key group your distribution trusts, and put its public key ID in `MEDIA_SIGNED_URL_KEY_ID` |

On staging the container runs as the non-root user `app`, which is not the host user that owns the files. Mounted files must therefore be readable by "others" (for example `644`). Protect them with a `700` parent directory rather than by keeping the file at `600`.

#### Enabling the storage quota (both environments)

- The bucket must never have had versioning enabled. Startup fails otherwise.
- A new database has an uninitialized ledger. Bootstrap it once:
  1. Start with `MEDIA_STORAGE_QUOTA_ENABLED=true`, `MEDIA_STORAGE_INITIALIZE=true`, `MEDIA_UPLOAD_ENABLED=false` and `MEDIA_STORAGE_CLEANUP_ENABLED=false`. Startup refuses to initialize while uploads or cleanup are on.
  2. After the app starts successfully, set `MEDIA_STORAGE_INITIALIZE=false` and turn uploads and cleanup back on.
  3. Apply the change. Locally, restart `./mvnw spring-boot:run`. On staging, recreate the backend (`up -d --no-deps --no-build backend`); an env change does not need an image rebuild.
- Never run two backends against the same bucket, for example local and staging sharing a bucket. The ledger and cleanup assume a single writer per bucket.

### Run locally

Run these on the **developer laptop**, from the repo root. The app resolves `./.env` and `./local/...` relative to the working directory, so an IDE run configuration also needs the repo root as its working directory.

```bash
# 1. Create the local database "pulse_chat" (skipped if it already exists)
bash scripts/create-db.sh

# 2. Create .env and put the credential files in local/ (see Configuration)

# 3. Start the API; Flyway applies migrations on startup
./mvnw spring-boot:run
```

Smoke test, from a second terminal on the laptop:

```bash
curl -i http://localhost:8080/api/users/me
# Expect HTTP 401 with error code NO_TOKEN; this means the server and auth filter are running
```

Notes:

- Docker is not needed to run the app locally.
- Pushes go out only if you set `NOTIFICATION_OUTBOX_ENABLED=true` in `.env`.
- Point `.env` at the local Firebase project, bucket and CloudFront distribution, never at staging resources.

### Run on staging

Staging runs as Docker Compose on the **staging server**. The server never builds or pulls the backend image: `compose.server.yaml` sets `build: !reset null` and `pull_policy: never`. You build the image on the developer laptop and load it on the server. Every server command uses the same flags as `scripts/backup-staging-db.sh`:

```bash
docker compose --env-file .env.staging -f compose.staging.yaml -f compose.server.yaml <command>
```

The examples use `sudo`; drop it if your server user is in the `docker` group. The systemd backup unit expects the deployment directory to be `/home/ubuntu/pulse-chat-backend`. If you deploy elsewhere, edit the unit.

**1. Build and ship the image** (developer laptop, repo root)

```bash
TAG=staging-002   # use a new, unused tag for every release
docker buildx build --platform linux/amd64 --load -t "pulse-chat-backend:$TAG" .
docker image save "pulse-chat-backend:$TAG" -o "staging/pulse-chat-backend-$TAG.tar"
scp "staging/pulse-chat-backend-$TAG.tar" <user>@<server-host>:/home/ubuntu/pulse-chat-backend/
```

On the first deployment, or when one of these files changes, also copy them into the deployment directory:

- `compose.staging.yaml`, `compose.server.yaml`, `Caddyfile`, `scripts/`, `deploy/`, `.env.staging`
- `staging/service-account.json` and `staging/cloudfront-signing-private.pem`

Copy those two credential files one at a time, not the whole `staging/` directory, which can hold other material. Never copy `.env` or `local/` to the server.

**2. Load the image and switch the backend** (staging server, deployment directory)

```bash
sudo docker image load -i "pulse-chat-backend-<tag>.tar"
# Edit .env.staging so that BACKEND_IMAGE=pulse-chat-backend:<tag>
sudo docker compose --env-file .env.staging -f compose.staging.yaml -f compose.server.yaml config -q
sudo docker compose --env-file .env.staging -f compose.staging.yaml -f compose.server.yaml up -d --no-deps --no-build backend
```

`config -q` validates the merged configuration without printing resolved values. On the first deployment, run only the load, edit and validate steps here. Skip the final `up` command and continue with the first-deployment steps below.

**First deployment only** (staging server). These steps come before the backend's first start. They apply only to staging because the backend there connects as the non-superuser role `pulse_chat_staging_app`, and no migration creates that role. The local setup connects as `postgres` and needs nothing similar.

```bash
sudo docker compose --env-file .env.staging -f compose.staging.yaml -f compose.server.yaml up -d db
sudo docker compose --env-file .env.staging -f compose.staging.yaml -f compose.server.yaml exec db psql -U postgres -d pulse_chat_staging
```

```sql
CREATE ROLE pulse_chat_staging_app LOGIN;
\password pulse_chat_staging_app
-- enter the same value as DB_PASSWORD when prompted
ALTER DATABASE pulse_chat_staging OWNER TO pulse_chat_staging_app;  -- fresh database only
ALTER SCHEMA public OWNER TO pulse_chat_staging_app;               -- fresh database only
```

If the storage quota is enabled, bootstrap the ledger now (see [Enabling the storage quota](#enabling-the-storage-quota-both-environments)). Then start the backend and Caddy:

```bash
sudo docker compose --env-file .env.staging -f compose.staging.yaml -f compose.server.yaml up -d --no-build backend caddy
```

**3. Verify**

```bash
# Staging server
sudo docker compose --env-file .env.staging -f compose.staging.yaml -f compose.server.yaml ps
sudo docker compose --env-file .env.staging -f compose.staging.yaml -f compose.server.yaml logs --tail 80 backend caddy

# Developer laptop
curl -i https://<your-domain>/api/users/me   # expect 401 NO_TOKEN over valid HTTPS
```

## Database Migrations

Flyway applies the files in `src/main/resources/db/migration` when the app starts, in both environments. To change the schema, add a new `V<next>__<description>.sql` file; never edit a migration that has already been applied. Rolling back the backend image does **not** undo migrations.

| File | Change |
|---|---|
| `V1__create_users_and_devices.sql` | `users` and `devices` tables |
| `V2__create_contacts_table.sql` | `contacts` table |
| `V3__add_contact_direct_key.sql` | Direct key on contacts |
| `V4__create_chat_schema.sql` | Device FCM/presence columns; `conversations`, `conversation_participants`, `messages`, `notification_outbox` |
| `V5__allow_deleted_message_without_content.sql` | Deleted messages may have no content |
| `V6__add_message_version_and_receipts.sql` | Message versioning and receipts |
| `V7__separate_message_and_transfer_status.sql` | Message status becomes `CREATED`/`EDITED`/`DELETED`, separate from transfer status |
| `V8__add_user_avatar_object_key.sql` | `users.avatar_object_key` |
| `V9__add_contact_and_conversation_search_indexes.sql` | Search indexes |
| `V10__add_list_and_outbox_performance_indexes.sql` | List and outbox indexes |
| `V11__add_skipped_outbox_status.sql` | `SKIPPED` outbox status |
| `V12__create_media_upload_quota_usage.sql` | Daily upload counters |
| `V13__create_media_storage_ledger.sql` | Storage usage and object ledger |
| `V14__create_media_upload_rate_usage.sql` | Per-minute upload counters |

The two environments handle the schema differently:

- **Local**: `spring.flyway.baseline-on-migrate=true` with `baseline-version=2`. On a non-empty schema that has no Flyway history, Flyway baselines at version 2 and applies V3 onward. Hibernate also runs with `ddl-auto=update`.
- **Staging**: Compose turns baseline-on-migrate off and sets `ddl-auto=validate`. Flyway therefore expects an empty schema or an existing history table, and Hibernate only checks the schema without changing it.

## Testing

Run on the **developer laptop**, from the repo root:

```bash
./mvnw test
```

| Test | Type |
|---|---|
| `src/test/java/com/example/chat/PulseChatBackendApplicationTests.java` | `@SpringBootTest` context load |
| `src/test/java/com/example/chat/service/ConversationServiceIntegrationTest.java` | `@SpringBootTest` against the configured database |
| `src/test/java/com/example/chat/service/ContactServiceTest.java`, `DeviceServiceTest.java`, `NotificationOutboxProcessorTest.java`, `OutboxClaimServiceTest.java`, `UserServiceTest.java` | Mockito unit tests |

- No test profile exists, so the two `@SpringBootTest` classes use `application.properties`. They need the full local setup: PostgreSQL, `.env`, and `local/service-account.json`.
- `src/test/resources/mockito-extensions/org.mockito.plugins.MockMaker` selects Mockito's subclass mock maker.
- Staging never runs tests: the `Dockerfile` builds with `-Dmaven.test.skip=true`. Run the tests on the laptop before you build a staging image.

## Deployment & Operations

- **Release flow**:
  1. Run the tests on the laptop.
  2. Build a `linux/amd64` image with a new tag and save it as a tar.
  3. Copy the tar to the server and `docker image load` it.
  4. Set `BACKEND_IMAGE` and recreate only the backend (`up -d --no-deps --no-build backend`). There is a short downtime because only one backend container runs.
  5. To roll back, point `BACKEND_IMAGE` at the previous tag and recreate the backend. Database migrations stay applied.
- **Image**: the `Dockerfile` copies only `mvnw`, the wrapper properties, `pom.xml` and `src/main`, so env files and credentials never enter the image. The runtime stage runs `java -jar /app/app.jar` as user `app` on port 8080.
- **Compose topology on the staging server**:
  - `db`: `postgres:17-bookworm`, data in the named volume `postgres_data`, health check, host port `127.0.0.1:5433`.
  - `backend`: starts once `db` is healthy; host port `127.0.0.1:8082`; mounts the two staging credential files read-only.
  - `caddy`: publishes ports 80 and 443; certificates live in the `caddy_data` and `caddy_config` volumes.
  - `compose.server.yaml` sets memory limits (db 384 MB, backend 896 MB with `-Xmx512m`, caddy 128 MB), `restart: unless-stopped`, Postgres `max_connections=30` and rotating JSON logs (10 MB × 3).
- **Caddy**: the `Caddyfile` is just `{$SERVER_DOMAIN} { reverse_proxy backend:8080 }`. Caddy terminates HTTPS for `SERVER_DOMAIN`, gets the certificate automatically, and forwards to the backend over the Compose network. This needs a correct DNS record and ports 80 and 443 open. Local runs have no proxy.
- **Caution**: `compose.staging.yaml` on its own (without the server override) still has `build: context: .`. If you run it anywhere, it builds and starts a stack that uses the staging credentials and bucket. Never run it while the staging server is live.
- **Database backup** (staging server only):
  - What it does: `scripts/backup-staging-db.sh` runs as root through `deploy/pulse-chat-backup.service`. The timer `deploy/pulse-chat-backup.timer` triggers it daily at 03:00 Asia/Ho_Chi_Minh, and `Persistent=true` runs a missed backup on the next boot.
  - Steps the script takes:
    1. Takes a `flock` so two backups cannot run at once.
    2. Requires the backup directory to exist and not be a symlink (default `/home/ubuntu/pulse-chat-backups`).
    3. Requires at least 1 GiB free.
    4. Runs `pg_dump -Fc` of `pulse_chat_staging` through `docker compose exec`.
    5. Verifies the archive by reading it with `pg_restore --file=/dev/null`.
    6. Publishes it as `lightsail-auto-<UTC timestamp>.dump` with mode `600`.
    7. Only then deletes this job's archives older than 7 days.
  - Install it on the staging server, from the deployment directory:

    ```bash
    install -d -m 700 /home/ubuntu/pulse-chat-backups
    sudo install -m 644 deploy/pulse-chat-backup.service /etc/systemd/system/pulse-chat-backup.service
    sudo install -m 644 deploy/pulse-chat-backup.timer /etc/systemd/system/pulse-chat-backup.timer
    sudo systemctl daemon-reload
    sudo systemctl start pulse-chat-backup.service          # first run; check the log before enabling the timer
    sudo journalctl -u pulse-chat-backup.service -n 30 --no-pager
    sudo systemctl enable --now pulse-chat-backup.timer
    ```

  - Limits: backups stay on the same server, so copy verified dumps somewhere else yourself. They do not include Firebase users or S3 objects.
  - Local: there is no backup automation, because the script is tied to the staging Compose files and database name. Use `pg_dump` by hand if you need to keep local data.

## Demo

### Screenshots

### Video

# storage-service

Keeps the files of every project (template headers, inbox attachments, campaign media, contact imports)
and counts them against a storage quota per organisation and per project. It also keeps the users'
profile pictures and the organisations' logos and favicons, which count against no quota.

It does not send anything to WhatsApp, does not sign users in, and does not know whether an organisation
or project exists: the gateway checks that before a request arrives.

How it works inside: [architecture.md](src/main/resources/docs/architecture.md). Profile pictures for the
frontend: [guide 119](docs/guide/119-profile-picture-frontend-guide.md); logo and favicon:
[guide 128](docs/guide/128-logo-and-favicon-frontend-guide.md).

## Requirements

- Java 21. Maven through `./mvnw`. Spring Boot 3.5.6.
- MySQL 8, Redis (rate limits), Kafka (audit events) and Eureka.
- A directory for the files, or an S3-compatible store.

## Configuration

Settings are read from real environment variables, then `./.env`, then `../platform.env`, then the
defaults in `application*.yml`. [.env.example](.env.example) lists every variable.

| Variable | Needed for |
|---|---|
| `REDIS_PASSWORD`, `EUREKA_PASSWORD` | Rate limits; being found by the other services |
| `PROFILE_IMAGE_SECRET`, `PROFILE_IMAGE_BASE_URL` | Profile pictures, logos and favicons. Without both, their upload and delete answer 503 |
| `STORAGE_PROVIDER` | `local` (default, files under `LOCAL_STORAGE_ROOT`) or `s3` with `S3_BUCKET` |
| `STORAGE_SERVICE_URL` | The start of every file link with the local provider. The other services open these links |
| `INTERNAL_API_AUTH_ENABLED` | **Off by default: anyone who can reach the port can use every route, `/internal/**` included.** Turning it on needs a key for every client listed under `security.clients` |

The database and shared addresses come from `platform.env`.

Profiles: `dev` is the default and is used on the dev server. Hibernate updates the tables there.
`prod` uses the Flyway migrations, S3 and the API key check. It has never been deployed.

## Build and test

```bash
./mvnw clean verify
```

The tests need no running MySQL, Redis or Kafka. `StorageMySqlTest` checks the migrations and the SQL, and is
skipped unless you give it a MySQL. It creates the schema `nc_test_storage`; never point it at a shared server:

```bash
./mvnw test -Dtest=StorageMySqlTest -Dstorage.mysql.url=jdbc:mysql://127.0.0.1:3407/
```

## Run locally

Set the database, Redis and Kafka to your own copies: `platform.env` may point at the shared ones.

```bash
DB_URL=jdbc:mysql://localhost:3306/apargo_storage DB_USERNAME=root DB_PASSWORD=yourpassword \
REDIS_HOST=localhost KAFKA_BOOTSTRAP_SERVERS=localhost:9092 AUDIT_ENABLED=false \
EUREKA_ENABLED=false ./mvnw spring-boot:run
```

A project needs a quota before its first upload, or every file is refused with `QUOTA_NOT_PROVISIONED`:
`PUT /internal/quota/org`, then `PUT /internal/quota/project`.

## Endpoints

Port 8030. Swagger: `/swagger-ui.html`.

| Path | Use |
|---|---|
| `POST /api/v1/media/upload`, `POST /api/v1/media/upload/batch` | Upload one file, or up to 20 |
| `GET /api/v1/media`, `GET /api/v1/media/{id}`, `GET /api/v1/media/{id}/download-url` | List and read |
| `DELETE /api/v1/media/{id}`, `DELETE /api/v1/media/batch`, `POST /api/v1/media/{id}/restore` | Delete, and restore within 7 days |
| `GET /api/v1/media/serve/**` | The file itself (local provider). This path may never change: stored links use it |
| `/api/v1/media/uploads/**` | Direct upload to S3. Off |
| `GET /api/v1/quota` | The project's usage and limit |
| `/api/v1/profile-images` | Profile pictures |
| `/api/v1/org/brand-assets`, `/api/v1/system/brand-assets`, `GET /api/v1/brand-assets/{id}` | Logo and favicon of an organisation and of the platform; the last is public |
| `/internal/quota/**`, `DELETE /internal/media/**` | Set quotas; remove every file of a project or organisation |
| `/actuator/health`, `/actuator/prometheus` | Health and metrics |

## Operations

- **Deploy:** a push to `main` runs `.github/workflows/deploy.yaml`: pull, build with tests, restart
  `java-apargo-storage.service` in the `apargo_storage_mysql` folder.
- **Files:** with the local provider they are in `media-uploads` inside that folder. They are not in the
  database, so back up both.
- **Logs:** `journalctl -u java-apargo-storage.service`. Search by `trace=` (`meta.traceId` of the
  response) or `req=` (`X-Request-Id`).
- **Every upload fails with 409 `QUOTA_NOT_PROVISIONED`:** the organisation or project has no quota row.
- **Deleted files stay on disk:** normal for 7 days; the purge job then removes them.

# Storage service: architecture

## Structure

Ports and adapters. Dependencies point inward.

| Package | Holds |
|---|---|
| `domain` | `Media`, `UploadSession`, `Quota`, `StorageKey` and their rules. No framework code |
| `application` | Use cases (`service`), the ports they offer (`port.in`) and need (`port.out`), audit events |
| `api` | Controllers by module, filters, the error mapping |
| `infrastructure` | MySQL, disk and S3, Redis, Tika, the outbox, scheduled jobs, Kafka |
| `config` | Spring wiring and the typed settings |
| `common` | Request and trace ids, error codes, header names |
| `com.apargo.platform.contract` | The audit event format shared by every service. Do not edit it here |

## Upload

`MediaController` → `MediaUploadService.uploadProxied`:

1. Check the file name, declared type and size.
2. Read the first 8 KB and detect the real type. The declared type must agree with it, and the detected
   type must be on the allowed list.
3. In one transaction: reserve the quota, write the `media` row as `PENDING` and an `upload_session`.
4. Write the file.
5. In one transaction: `media` becomes `ACTIVE`, the session `COMMITTED`, and `media.created` goes to the
   outbox.

If step 4 or 5 fails, the quota is released and the file removed. The row comes before the file, so a file
without a row should not exist; a row without a file is found by the session sweep.

A batch is the same path in a loop, one file at a time. It answers 200 with a result per file, in request
order; clients must read `failedCount`. After 3 storage failures in a row the rest are marked `SKIPPED`.
template-service depends on the shape of this result and on its error codes.

Limits are the same for every tenant: 16 MB per file, 8 MB for an image. Changing them needs a restart.

**Direct upload** (`/uploads`): the client sends the file straight to S3 with a signed link. Off, and not
possible with the local provider.

**Idempotency.** Uploads must carry `X-Idempotency-Key`. `IdempotencyGuard` records it per tenant for
24 hours with the media id. In a batch, file `n` uses `<key>:<n>`. A repeat of the same key:

| First upload | Answer |
|---|---|
| Finished | Its result; nothing is stored again. If the file has been deleted since, the upload runs again |
| Still running | 409, the caller may retry. After 5 minutes it counts as cut off by a stop, and the repeat runs |
| Failed | The upload runs again |
| Was for another file (name, type or size) | 409, never to be retried with that key |

**`X-Quota-Policy: overdraft`** counts a file without refusing it when the quota is full. Messaging uses it
so that a customer's attachment is never lost. It needs the scope `quota:overdraft`.

## Read

A response carries the media id and a link, never the storage key. The local provider's link is
`/api/v1/media/serve/<key>`; S3 gives a signed link, or a CloudFront one. Serving checks that the key
belongs to the tenant in the headers (none: 400), and always sends the file as an attachment, with the type
detected at upload. At most 32 files are sent at once; more get 503.

Another tenant's file is 404, not 403: a 403 would confirm that it exists.

## Delete

Delete marks the row `DELETED`, releases the quota and sets `purge_after`: 7 days later, or now for a
permanent delete. The file goes later, by the outbox handler or the purge job, so a failed transaction can
never leave a row whose file is already gone. Until then the file can be restored.

**Teardown** (`DELETE /internal/media/...`) removes every file of a project or organisation in batches of
500. Each batch writes the next one to the outbox, so no request waits for it.

## Quota

One row per organisation (`org_storage`) and per project (`project_storage`). An upload reserves on both,
project first, each with one conditional `UPDATE ... WHERE used_bytes + ? <= max_bytes`. The database keeps
the limit, with no lock held and no retry loop. The fixed order prevents deadlocks.

There is no automatic provisioning: the organisation service sets both limits.

## Background work

| Job | When | Does |
|---|---|---|
| Outbox | every second | Hands events to handlers: physical delete, teardown, scan. 10 attempts, then `FAILED` |
| Session sweep | every 5 min | Releases uploads left unfinished for 30 minutes |
| Purge | every 10 min | Removes files whose 7 days are over |
| Quota reconciliation | 03:00 | Compares used bytes with the files and corrects the difference |
| Orphan scan | 03:30 | Removes files older than a day that have no row |
| Record clean-up | 04:00 | Dispatched outbox rows after 7 days, expired idempotency records |

Every job except the outbox takes a lease in `scheduler_lock`, so one running copy does the work. Outbox
rows are claimed with `FOR UPDATE SKIP LOCKED`, so copies share them. A claim lasts 10 minutes
(`next_retry_at`): an event whose handling was cut off by a stop is then handled again, so handlers must
accept the same event twice.

## Callers and rate limits

`SecurityConfig` lists the filters in order. With `security.api-key-enabled` on, a caller sends its key in
`X-Internal-Api-Key`; each client has its own scopes. The key says who is calling, the `X-Org-Id` and
`X-Project-Id` headers say for which tenant. With it off, every caller has every scope.

Rate limits are token buckets in Redis, per project. Uploads: 300 a minute per project, and 60 per user when
`X-User-Id` is sent. If Redis is down, requests pass.

## Profile pictures

User scope: no tenant, quota or table. The id is `<random>-<signature>.<ext>`, signed with the user id, so
the service can check the owner without a row and the public link does not show who it is. Auth stores which
picture a user has.

## Brand images

An organisation's logo and favicon, built the same way: organisation scope, no project, quota or table, and the id
is signed with the organisation id. Upload and delete are under `/api/v1/org/brand-assets`,
or `/api/v1/system/brand-assets` for the platform's own images (signed with id 0); the public link is
`/api/v1/brand-assets/{id}`, because the sign-in page shows it. The Organization service stores the link. Without a
table, a file that was uploaded but never saved there cannot be found; small sizes and 20 uploads an hour per
organisation keep that small.

## Audit events

Business changes go to Kafka (`apargo.audit.events`) after commit. Failing to publish never fails a request;
the event is written to the log instead. `StorageAuditEvents` is the only place that builds them,
`StorageAuditEventType` lists them. They never contain file names, storage keys or links.

Not audited: reads, 4xx answers, repeated uploads and deletes that changed nothing.

## Tables

`media`, `upload_session`, `org_storage`, `project_storage`, `idempotency_record`, `outbox_event`,
`scheduler_lock`. `media_audit` is no longer written; audit events replaced it. Migrations are recorded in
`storage_flyway_schema_history`, because other services use the same database.

## Decisions

| Decision | Reason |
|---|---|
| Outbox table, not a broker | An event must commit together with the change it describes; a broker cannot do that |
| Rate limits fail open | A Redis outage must not stop uploads; the quota still bounds storage |
| Job locks in MySQL, not Redis | The lock lives with the data it protects |
| No deduplication of equal files | It would tell one tenant that another already has the file |
| No check of a file's inside (pages, pixels) | Nothing here opens the files |
| Malware scanning is wired but off | There is no scanner yet. `media.scanning.provider` selects one |
| 507 for a full quota | Clients already handle it |

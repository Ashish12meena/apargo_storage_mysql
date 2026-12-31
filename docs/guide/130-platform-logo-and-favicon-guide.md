# Platform logo and favicon

**For:** the system admin panel. **Date:** 2026-12-31.

The platform's own logo and favicon, shown to everyone who has no white-label brand. Upload the image to storage, then save its link on the platform branding.

**Base URL (dev):** `https://apargo.gateway.aigreentick.com`. **Header:** `Authorization: Bearer <token>`. Do not send an organization or a project.

| Call | Use | Permission |
|---|---|---|
| `POST /api/v1/system/brand-assets` | Upload an image | `system.organizations.update` |
| `DELETE /api/v1/system/brand-assets/{mediaId}` | Delete a replaced image | `system.organizations.update` |
| `GET /api/v1/system/branding/platform` | Read the saved branding | `system.organizations.view` |
| `PUT /api/v1/system/branding/platform` | Save the branding | `system.organizations.update`, role `system-admin` |

## Set or change an image

**1. Upload it**

```
POST /api/v1/system/brand-assets
Content-Type: multipart/form-data
fields: type = LOGO, file = <the image>
```

`201`:

```json
{
  "data": {
    "mediaId": "3f2a…-9bc1….png",
    "url": "https://apargo.gateway.aigreentick.com/api/v1/brand-assets/3f2a…-9bc1….png"
  }
}
```

**2. Save the `url`**

```
PUT /api/v1/system/branding/platform
```

```json
{
  "brandName": "AiGreenTick",
  "logoUrl": "<url of the LOGO>",
  "logoDarkUrl": "<url of the LOGO_DARK>",
  "faviconUrl": "<url of the FAVICON>"
}
```

**Send every field you want to keep, not only the changed one.** This call replaces the whole platform branding: a field that is missing or empty goes back to the built-in value. Read the current values with the `GET` first.

**3. Delete the old image**, only after step 2 succeeds and only if it was uploaded this way. Its `mediaId` is the last part of its `url`:

```
DELETE /api/v1/system/brand-assets/{old mediaId}      → 204
```

## Types

| `type` | Save it in | Formats | Largest |
|---|---|---|---|
| `LOGO` | `logoUrl` | JPG, PNG, WebP | 1 MB |
| `LOGO_DARK` | `logoDarkUrl` | JPG, PNG, WebP | 1 MB |
| `FAVICON` | `faviconUrl` | PNG, ICO | 200 KB |

SVG is not accepted. Up to 20 uploads per hour, shared by all system admins.

## Show an image

Use the saved `url` directly in `<img src>` or `<link rel="icon" href>`. It needs no token, so it also works on the sign-in page, and it does not expire.

## Errors

| Status | `code` | When |
|---|---|---|
| 401 | `UNAUTHENTICATED` | Not signed in |
| 403 | | Not a system user, or no permission |
| 404 | `MEDIA_NOT_FOUND` | No such image, or it belongs to an organization |
| 413 | `MEDIA_TOO_LARGE` | Over the size for this `type` |
| 415 | `CONTENT_TYPE_NOT_ALLOWED` | Not a format for this `type` |
| 422 | `VALIDATION_FAILED` / `MEDIA_INVALID` | `type` or `file` is missing or wrong / the file is empty |
| 422 | | On the `PUT`: a field is not valid, for example a link that is not `https://` |
| 429 | `RATE_LIMITED` | Too many uploads; `Retry-After` says how long to wait |

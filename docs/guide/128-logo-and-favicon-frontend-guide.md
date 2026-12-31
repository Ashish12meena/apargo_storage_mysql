# Organization logo and favicon

**For:** the frontend developer. **Date:** 2026-12-30.

Upload the image to storage, then save its link on the branding. These images do not use the organization's storage quota.

**Base URL (dev):** gateway `http://146.88.24.123:8085`. **Headers:** `Authorization: Bearer <token>`, `X-Org-Id`. Do not send a project.

**Permission:** `organization.settings.update`.

## Set or change an image

**1. Upload it**

```
POST /api/v1/org/brand-assets
Content-Type: multipart/form-data
fields: type = LOGO, file = <the image>
```

`201`:

```json
{
  "data": {
    "mediaId": "3f2a…-9bc1….png",
    "url": "http://146.88.24.123:8085/api/v1/brand-assets/3f2a…-9bc1….png"
  }
}
```

**2. Save the `url`** with `PUT /api/v1/organizations/branding`, in the field for that image.

**3. Delete the old image**, only after step 2 succeeds and only if it was uploaded this way. Its `mediaId` is the last part of its `url`:

```
DELETE /api/v1/org/brand-assets/{old mediaId}      → 204
```

## Platform logo and favicon (system panel)

The same steps, with these paths and without `X-Org-Id`. Permission: `system.organizations.update`.

| Step | Call |
|---|---|
| Upload | `POST /api/v1/system/brand-assets` |
| Save the `url` | `PUT /api/v1/system/branding/platform` |
| Delete the old image | `DELETE /api/v1/system/brand-assets/{old mediaId}` |

## Types

| `type` | Use | Formats | Largest |
|---|---|---|---|
| `LOGO` | Logo | JPG, PNG, WebP | 1 MB |
| `LOGO_DARK` | Logo for dark mode | JPG, PNG, WebP | 1 MB |
| `FAVICON` | Browser tab icon | PNG, ICO | 200 KB |

SVG is not accepted. Up to 20 uploads per hour for each organization.

## Show an image

Use the saved `url` directly in `<img src>` or `<link rel="icon" href>`. It needs no token, so it also works on the sign-in page, and it does not expire.

## Errors

| Status | `code` | When |
|---|---|---|
| 401 | `UNAUTHENTICATED` | Not signed in |
| 403 | | No access to the organization, or no permission |
| 404 | `MEDIA_NOT_FOUND` | No such image, or it belongs to another organization |
| 413 | `MEDIA_TOO_LARGE` | Over the size for this `type` |
| 415 | `CONTENT_TYPE_NOT_ALLOWED` | Not a format for this `type` |
| 422 | `VALIDATION_FAILED` / `MEDIA_INVALID` | `type` or `file` is missing or wrong / the file is empty |
| 429 | `RATE_LIMITED` | Too many uploads; `Retry-After` says how long to wait |

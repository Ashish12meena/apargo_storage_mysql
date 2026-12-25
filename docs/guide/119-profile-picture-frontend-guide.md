# Profile picture

**For:** the frontend developer (admin panel and user panel). **Date:** 2026-12-25.

A signed-in user sets their own picture. The calls are the same in both panels.

**Base URL (dev):** gateway `http://146.88.24.123:8085`. **Header:** `Authorization: Bearer <token>`. Do not send an organization or project.

## Set or change the picture

**1. Upload the image**

```
POST /api/v1/profile-images
Content-Type: multipart/form-data      field name: file
```

`201`:

```json
{
  "data": {
    "mediaId": "3f2a…-9bc1….jpg",
    "url": "http://146.88.24.123:8085/api/v1/profile-images/3f2a…-9bc1….jpg"
  }
}
```

**2. Save it on the user** with both values from step 1:

```
PUT /api/v1/auth/profile/avatar
{ "mediaId": "3f2a…-9bc1….jpg", "url": "http://…" }
```

**3. Delete the old picture**, only after step 2 succeeds and only if the user had one uploaded this way:

```
DELETE /api/v1/profile-images/{old mediaId}      → 204
```

## Show the picture

Use the saved `url` directly: `<img src="{url}">`. It needs no token and does not expire. If the user has no picture, show their initials.

## Remove the picture

1. `DELETE /api/v1/auth/profile/avatar`
2. `DELETE /api/v1/profile-images/{mediaId}`

## Rules

- JPG, PNG or WebP, up to **2 MB**.
- Crop and resize in the browser (for example 512 × 512) and upload the result. This keeps it small and also removes the location that phone photos carry; the link is public.
- Up to 10 uploads per hour for each user.

## Errors

| Status | `code` | When |
|---|---|---|
| 401 | `UNAUTHENTICATED` | Not signed in |
| 404 | `MEDIA_NOT_FOUND` | No such picture, or it belongs to another user |
| 413 | `MEDIA_TOO_LARGE` | Over 2 MB |
| 415 | `CONTENT_TYPE_NOT_ALLOWED` | Not a JPG, PNG or WebP |
| 422 | `VALIDATION_FAILED` / `MEDIA_INVALID` | No `file` field / the file is empty |
| 429 | `RATE_LIMITED` | Too many uploads; `Retry-After` says how long to wait |

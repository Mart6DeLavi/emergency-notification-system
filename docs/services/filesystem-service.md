# filesystem-service

## Role

Stores incident evidence (photos and videos), runs content moderation before an emergency is submitted, and returns short-lived download URLs. It is the only service that talks to Amazon S3.

## Technology

| Item | Value |
|---|---|
| Language | Kotlin 2.0 |
| Framework | Spring Boot |
| Port | `8002` |
| Database | PostgreSQL `Sensa_File_System_Service` |
| Object storage | Amazon S3 |
| Moderation | DJL + ONNX NSFW model |
| Events | Kafka producer `file.moderated` |
| Auth | JWT Bearer |

## API

| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/v1/files` | Batch multipart upload; part name `files` |
| `PATCH` | `/api/v1/files/link` | Attach file ids to an emergency |
| `GET` | `/api/v1/files/{id}/url` | Short-lived presigned S3 GET URL |
| `GET` | `/api/v1/files/{id}` | File metadata |
| `DELETE` | `/api/v1/files/{id}` | Delete metadata and S3 object |

`POST /files` returns a list of per-file results:

```json
[
  {
    "fileId": 12,
    "url": "https://...",
    "moderationStatus": "APPROVED",
    "confidencePercentage": 96.4
  }
]
```

Rejected files are persisted with `moderationStatus=REJECTED` and `url=null`; they are not uploaded to S3.

## Upload flow

```text
receive multipart files
  → validate extension / MIME type
  → save to temporary file
  → image: run NSFW model once
  → video: probe duration, extract frames, run NSFW model per frame
  → if rejected: persist REJECTED, no S3
  → if approved: upload to S3, persist APPROVED
  → emit file.moderated
  → delete temporary files/frames
```

Video frames are extracted with ffmpeg. The service supports batch upload so the mobile client can show a per-file ✅/❌ result before creating the emergency.

## Linking

`PATCH /api/v1/files/link` accepts:

```json
{
  "emergencySituationId": 10,
  "fileIds": [12, 13]
}
```

It sets `emergency_situation_id` on the files owned by the current user and returns their metadata.

## Kafka event

Topic `file.moderated`:

```json
{
  "fileId": 12,
  "userId": "uuid",
  "moderateResult": "APPROVED",
  "emergencySituationId": 10
}
```

Both approved and rejected results are emitted for audit/integration.

## Storage

The `files` table contains the file id, owner user id, S3 URL (nullable for rejected files), original filename, moderation status/confidence, emergency id and creation time.

## Interactions

- ← API gateway / mobile clients: multipart upload, metadata, presigned URL.
- → S3: object upload and presigned URL generation.
- → local ML model: moderation.
- → PostgreSQL: metadata.
- → Kafka: `file.moderated`.
- No direct calls to emergency or notification services; linking is done by the client/API.

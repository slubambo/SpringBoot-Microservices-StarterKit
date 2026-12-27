# Template service

A small notes API that shows how a service in this kit is built. Do not edit it to make your own service. Copy it with one command from the root of the repository:

```bash
./scripts/new-service.sh orders 8200
```

That creates `orders-service` on port 8200 and connects it to the build, the gateway, the API docs, Docker Compose, Kubernetes and the database.

## What to look at

| To learn how to | Look at |
|---|---|
| Validate input | `NoteRequest` |
| Record who changed what, and when | `Note`, which extends `UserDateAudit` |
| Limit access to the owner or to admins | `NoteService` |
| Return a list in pages | `NoteController.list` |
| Call another service, and cope when it fails | `UserServiceClient` |
| React to something that happened in another service | `WelcomeNotes` |
| Change the database | `src/main/resources/db/migration` |
| Test all of this over HTTP | `NoteApiTests` and `WelcomeNoteTests` |

Security, auditing, error answers and API docs come from the `service-common` module.

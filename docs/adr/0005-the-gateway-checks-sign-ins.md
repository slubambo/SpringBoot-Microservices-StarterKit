# The gateway checks every minute whether someone is still signed in

In 2.0 a suspended user could go on until their token expired, and nobody could sign out. Now the user service keeps a record of each sign-in, and each token names the one it belongs to. The gateway already asks the user service for a token for each service ([decision 4](0004-each-token-works-at-one-service.md)), so we let it ask again every minute. The user service refuses when the sign-in has ended or the account is not active, and it puts the user's current roles in the new token.

## Considered options

- **Short access tokens with a refresh token.** The usual answer, but every web and mobile app then has to store a second secret, renew in time, and handle several requests that renew at once. Here clients keep one token and need no extra code.
- **A shared list of cancelled tokens in Valkey.** Takes effect at once everywhere, but makes Valkey a required part, and we would have to choose between letting everyone in and nobody when it is down. It also does not update roles.
- **Ask the user service on every request.** Also takes effect at once, but every request then waits for the user service and fails with it.

## Consequences

- It can take up to a minute before a suspension, new roles, or signing out through another copy of the gateway takes effect.
- The user service gets one small request a minute for each active user and service.
- When the user service is away, the gateway goes on with the last token it got until that token expires, which is at most 15 minutes. It tries again every 10 seconds. Someone who was suspended just before the user service went away can go on for that long too. We accept that, because otherwise nobody could work while the user service is away.
- `JWT_LIFETIME` is now only how long people stay signed in, so it can be longer than before.

# Every service verifies the token itself

In 1.x the gateway checked the token and passed the user on in a plain `session-user` header, which services trusted. Anything that could reach a service directly could claim to be anyone. Now the user service signs tokens with a private key and publishes the public key, and the gateway and every service verify the token with Spring Security's resource server support.

## Considered options

- **Keep the header and hide the services on a private network.** Simple, but one published port or one compromised service gives access to everything.
- **Share one signing secret with every service.** Each service could then also create tokens, so the weakest service protects them all.
- **Run Keycloak or another identity provider.** The right choice for single sign-on or social login, but it is a large thing to run before you can say hello. Because services only need an issuer and a key address, you can switch to one later by changing `JWT_ISSUER` and `JWKS_URI` and mapping its roles.

## Consequences

- A token cannot be withdrawn before it expires, so tokens are short-lived. [Decision 5](0005-the-gateway-checks-sign-ins.md) changed this.
- Clients of 1.x must sign in again, and code that read the `session-user` header has to use the token.

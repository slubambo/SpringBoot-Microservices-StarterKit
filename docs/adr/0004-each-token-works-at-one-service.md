# Each token works at one service

In 2.0 a token from signing in worked at every service, and services passed it along when they called each other. A token that leaked from the least careful service therefore opened all of them. Now each token names the one place it is meant for. The gateway swaps the client's token for one that works at the service the request goes to, and a service does the same before it calls another. The user service makes these tokens. It asks for the secret of the service that wants one, and has a list of who may call whom.

## Considered options

- **Name every service in the token from signing in.** No extra requests, but then the token still works everywhere, which is the problem we started with.
- **Let services call each other under their own name, without the caller.** Simple, but the next service no longer knows whose data it may show, so it has to trust every other service completely.
- **Give clients a token for each service.** Every web and mobile app would have to know which services exist behind the gateway.
- **Spring Authorization Server or Keycloak.** Both can exchange tokens. We follow the same standard, RFC 8693, so moving to one of them later mostly means changing `JWT_ISSUER`, `JWKS_URI` and `TOKEN_URI`. For a starter kit, one small endpoint is easier to run and to read.

## Consequences

- The first request of a user to a service takes one extra call to the user service. The gateway then keeps the token for a while, see [decision 5](0005-the-gateway-checks-sign-ins.md).
- When the user service is away, people can go on using the services they used in the last minutes, but not others.
- A service that calls others has to be on the list in the user service. `new-service.sh` adds it.
- The secret protects against a leaked token, not against a service that is taken over completely. That one can still act for the users who call it, but only at the services on its list.

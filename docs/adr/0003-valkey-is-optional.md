# Valkey is optional, and only counts sign-in attempts

Many microservice templates start with Redis for sessions or caching. This kit has no sessions, because the access token carries who the caller is, and its queries are too simple to need a cache. The one thing that needs a store shared by all gateways is the count of sign-in attempts, so only the optional `rate-limit` part uses one. We use Valkey, which is Redis under an open-source license and works with the same clients.

## Considered options

- **Start Valkey for everyone.** One more thing to run, secure and understand before the first request, for a feature many projects get from their load balancer.
- **Count attempts in the gateway's memory.** Nothing extra to run, but every extra gateway raises the limit, and a restart clears it.

## Consequences

- If Valkey is down, sign-in continues without the limit. We chose that over locking everyone out.
- When a service of yours does need a cache, Valkey is already in `docker-compose.yml`.

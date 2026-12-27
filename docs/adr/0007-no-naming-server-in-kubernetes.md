# There is no naming server in Kubernetes

With Docker Compose, services register with the naming server and find each other there. Kubernetes already does this: every service has a fixed name, and requests only go to copies that are ready. So in Kubernetes we leave the naming server out. The gateway and the services look for `user-service` in the same way as before, and `k8s/settings.yml` tells them that it is at `http://user-service:8000`. No code is different.

## Considered options

- **Run the naming server in Kubernetes too.** The same everywhere, but it is one more thing to run, and slower to notice changes. During an update, the gateway would send requests to copies that have already stopped, for up to several seconds.
- **Spring Cloud Kubernetes.** Asks Kubernetes for the list of services, so `k8s/settings.yml` would not need one. But then every service needs access to the Kubernetes API.
- **Leave the naming server out of Docker Compose as well.** Docker also gives services a fixed name. But starting services in an IDE, or a second copy of one, works better with a naming server, and learning how one works is a reason why people use this kit.

## Consequences

- Each service is listed in `k8s/settings.yml`. `new-service.sh` adds new ones.
- Kubernetes spreads connections over the copies of a service, not single requests. With few clients, one copy can get more work than another.

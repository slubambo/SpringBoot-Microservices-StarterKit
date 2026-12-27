# Kubernetes

These steps run the kit in a cluster on your own machine. You need Docker, `kubectl` and [kind](https://kind.sigs.k8s.io/), and about 4 GB of free memory for Docker.

## Start it

1. Copy the settings, if you do not have a `.env` file yet, and make a key to sign tokens with:

   ```bash
   cp .env.example .env
   openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out secrets/jwt.pem
   ```

   Write each value in `.env` without quotes and without a comment behind it. Docker Compose removes those, but Kubernetes would make them part of the value.

2. Create a cluster, build the images and load them into it. The first line gives the images the names that the files in `k8s` use, whatever your `.env` says:

   ```bash
   export DOCKERHUB_USERNAME=slubambo IMAGE_TAG=latest
   kind create cluster
   docker compose build
   kind load docker-image $(docker compose config --images | grep springboot-ms)
   ```

3. Start the kit, and wait until every service is ready:

   ```bash
   kubectl apply -k .
   kubectl -n starter-kit wait deployment --all --for condition=Available --timeout 300s
   ```

## Try it

Make the gateway reachable at the same address as with Docker Compose. Stop the Docker Compose stack first if it is running, because it uses the same port.

```bash
kubectl -n starter-kit port-forward service/api-gateway 18765:8765
```

Then open <http://localhost:18765/swagger-ui.html>. To run the smoke test, make the user service and the test mailbox reachable too, each in another terminal:

```bash
kubectl -n starter-kit port-forward service/user-service 18000:8000
kubectl -n starter-kit port-forward service/mail 18025:8025
```

```bash
NAMING_SERVER_PORT=none ./scripts/smoke-test.sh
```

`kind delete cluster` removes everything.

## How it is set up

`kustomization.yaml` in the root of the project lists everything. It is there, and not in the `k8s` folder, so that it can use the same files as Docker Compose.

| What | Where it comes from |
| --- | --- |
| Settings and passwords | `.env`, stored in the cluster as a Secret. Each service only gets the ones it needs. A setting that is missing there has its value from `.env.example`. |
| The key that signs tokens | `secrets/jwt.pem`, also a Secret |
| Settings that are different in Kubernetes | `k8s/settings.yml` |
| The services | One file each in `k8s`. `new-service.sh` adds one for a new service. |

After changing any of these, run `kubectl apply -k .` again. Kubernetes replaces the services that use it.

- **Health:** each service has a check for starting, for being alive and for being ready. A service gets requests only when it is ready.
- **Rights:** services run without root rights, cannot write to their own files, and have no access to the Kubernetes API.
- **No naming server:** Kubernetes already knows where every service is. [Decision 7](adr/0007-no-naming-server-in-kubernetes.md) explains this.

The optional parts, such as `events` and `observability`, are only set up for Docker Compose.

## Add a service to a cluster that is already running

`new-service.sh` connects the new service, but its database is only created when PostgreSQL starts for the first time. Create it by hand, here for `orders-service`:

```bash
kubectl apply -k .
kubectl -n starter-kit rollout status statefulset/postgres
kubectl -n starter-kit exec postgres-0 -- /docker-entrypoint-initdb.d/create-databases.sh orders_service
```

## Before you go to production

Go through [the security checklist](security.md#before-you-go-to-production) first. Then, for Kubernetes:

- **Use a managed database**, or an operator that takes care of backups. Set `DB_HOST` in each service, and take `k8s/postgres.yaml` out of `kustomization.yaml`.
- **Use your own mail server**, with the `MAIL_` settings in `.env`, and take `k8s/mail.yaml` out of `kustomization.yaml`.
- **Use your own images, with a fixed version** instead of `latest`, so that you know what runs and can go back. Add an entry for each service to `kustomization.yaml`:

  ```yaml
  images:
    - name: slubambo/springboot-ms-api-gateway
      newName: your-name/springboot-ms-api-gateway
      newTag: v1.0.0
  ```

- **Set every password and secret yourself.** If you forget one, the cluster uses the value from `.env.example`, which everyone can read.
- **Make the gateway reachable with HTTPS**, through the Ingress or Gateway of your cluster. Set `TRUSTED_PROXIES` as described in the security guide if you use the sign-in limit.
- **Keep passwords out of files.** Tools such as External Secrets or Sealed Secrets can fill the Secret from a safe place.
- **Run more than one copy** of each service, by setting `replicas`.

# Traces, metrics and logs

Off by default. To turn them on, add this to `.env` and start the stack again:

```bash
COMPOSE_PROFILES=observability
```

```bash
docker compose up -d --build --wait
```

This starts [Grafana](https://grafana.com/docs/opentelemetry/docker-lgtm/) with storage for all three, and turns on the `observability` Spring profile in the gateway and every service. With the profile off, nothing is sent.

## Follow one request

1. Make a request that uses more than one service, such as `GET /template/notes/1`.
2. Open Grafana at <http://localhost:13000>, go to **Explore** and choose **Tempo**.
3. Search for the service `template-service` and open a trace. It shows the time spent in the gateway, the template service and the user service.

Every log line written during a request has its trace id, in the console too: `[<trace id>-<span id>]`. To find the lines of one request, choose **Loki** and search for:

```
{service_name=~".+"} | trace_id="<trace id>"
```

Metrics are under **Prometheus**. They are sent every 15 seconds. A good first one is `http_server_requests_milliseconds_count`.

## Services started outside Docker

Start the service with the profile. It sends to `http://localhost:14318`, which Compose publishes.

```bash
./mvnw -DskipTests install   # once, and after changing a shared module
SPRING_PROFILES_ACTIVE=observability ./mvnw -pl template-service spring-boot:run
```

## In production

The Grafana container is for development: it has no sign-in and does not keep its data. Send to your own OpenTelemetry collector or provider instead:

| Variable | Meaning |
| --- | --- |
| `SPRING_PROFILES_ACTIVE=observability` | Turns sending on |
| `OTLP_ENDPOINT` | Base address of the collector, using OTLP over HTTP |
| `TRACE_SAMPLING` | Share of requests to trace. The default is `1.0`, every request. Use less under real load, such as `0.1` |

The settings are in `service-observability`, which every service gets through `service-common`.

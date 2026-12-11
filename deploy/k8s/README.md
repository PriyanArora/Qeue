# Kubernetes

- `base/` is the production shape of the app: the six workloads, their Services, configs and network policies. It names no namespace, image tag, data store or profile, and is never applied alone.
- `overlays/local/` adds the dev setup for kind: namespace `qeue-local`, `:local` images, in-cluster Postgres, RabbitMQ and Mailpit, the `local` profile and its seed data. Compose mounts its DB init script and broker config.
- `overlays/prod/` adds the real environment: registry images, the TLS Ingress, managed endpoints over TLS and egress rules. It is render only until [PRODUCTION_WIRING](../../docs/PRODUCTION_WIRING.md) fills its placeholders.

The manifests need Kubernetes 1.30 or later (the `preStop` sleep). `bash .github/scripts/check-manifests.sh` renders all three and checks their shape, as CI does.

## Local overlay on kind

Daily development uses Compose ([root README](../../README.md)); kind checks the deployable shape.

Create the secret file first. Kustomize turns it into `qeue-secret`; `local.env` is gitignored.

```sh
cp deploy/k8s/overlays/local/local.env.example deploy/k8s/overlays/local/local.env
```

Fill in fresh values for every key; the JWT key pair and the ticket secret are described in the [root README](../../README.md#configuration-notes). Then create the cluster, build, load, apply and port-forward:

```sh
kind create cluster
for svc in identity-service event-service registration-service notification-worker gateway-service; do
  docker build -t qeue/$svc:local --build-arg SERVICE=$svc .
done
docker build -t qeue/web-client:local web-client
kind load docker-image qeue/identity-service:local qeue/event-service:local qeue/registration-service:local qeue/notification-worker:local qeue/gateway-service:local qeue/web-client:local
kubectl apply -k deploy/k8s/overlays/local
kubectl -n qeue-local get pods
kubectl -n qeue-local port-forward svc/web-client 3000:8080
```

Open `http://localhost:3000` and sign in as the seed organizer `organizer@qeue.local` (password in the [root README](../../README.md)). Postgres uses `emptyDir` and RabbitMQ has no volume, so their data is lost when the pod restarts. Delete the cluster with `kind delete cluster`.

Backend services are `ClusterIP` only. Base `network-policy.yaml` denies all ingress, then admits web-client from anywhere, the gateway from web-client, the services from the gateway, and namespace `monitoring` to the management port. The local overlay's `network-policy.yaml` admits postgres, rabbitmq and mailpit only from their clients, and `monitoring` to rabbitmq's metrics. kind enforces them from v0.24. The namespace enforces the `restricted` Pod Security Standard, so every pod runs non-root.

Each broker service logs in as its own user (`qeue_event`, `qeue_registration`, `qeue_notification`); `qeue_admin` is the management UI login. `local.env` holds their four passwords.

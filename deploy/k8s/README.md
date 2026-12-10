# Local Kubernetes

Runs the stack on kind to check the deployable shape. Daily development uses Compose ([root README](../../README.md)).

Create the secret file first. Kustomize turns it into `qeue-secret`; `local.env` is gitignored.

```sh
cp deploy/k8s/overlays/local/local.env.example deploy/k8s/overlays/local/local.env
```

Fill in fresh values for every key; the JWT key pair and the ticket secret are described in the [root README](../../README.md#configuration-notes). Then create the cluster, build, load, apply and port-forward:

```sh
kind create cluster
for svc in identity-service event-service registration-service notification-worker gateway-service; do
  docker build -t qeue/$svc:local -f services/$svc/Dockerfile .
done
docker build -t qeue/web-client:local web-client
kind load docker-image qeue/identity-service:local qeue/event-service:local qeue/registration-service:local qeue/notification-worker:local qeue/gateway-service:local qeue/web-client:local
kubectl apply -k deploy/k8s/overlays/local
kubectl -n qeue-local get pods
kubectl -n qeue-local port-forward svc/web-client 3000:8080
```

Open `http://localhost:3000`. Postgres uses `emptyDir`, so its data is lost when the pod restarts. Delete the cluster with `kind delete cluster`.

Backend services are `ClusterIP` only. `network-policy.yaml` denies all ingress, then admits web-client from anywhere, the gateway from web-client, the services from the gateway, and postgres, rabbitmq and mailpit only from their clients. kind enforces it from v0.24. The namespace enforces the `restricted` Pod Security Standard, so every pod runs non-root.

Each broker service logs in as its own user (`qeue_event`, `qeue_registration`, `qeue_notification`); `qeue_admin` is the management UI login. `local.env` holds their four passwords.

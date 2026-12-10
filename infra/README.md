# Local Infrastructure

`docker-compose.yml` runs the full local platform. Setup, URLs and seed accounts are in the [root README](../README.md#run-the-full-local-app).

Run these from the repository root. Compose reads the root `.env` only through `--env-file`.

```sh
docker compose --env-file .env -f infra/docker-compose.yml up --build -d   # start
docker compose --env-file .env -f infra/docker-compose.yml ps              # status
docker compose --env-file .env -f infra/docker-compose.yml logs -f <service>
docker compose --env-file .env -f infra/docker-compose.yml down            # stop
docker compose --env-file .env -f infra/docker-compose.yml down -v         # stop and wipe database and broker volumes
```

The web client (`3000`) is the only port open to the network. The gateway, Postgres, RabbitMQ and Mailpit bind to `127.0.0.1`; the backend services publish no ports.

`deploy/k8s/base/01-create-databases.sh` creates the four service databases and users on the first start. Changing their passwords in `.env` needs `down -v`.

`deploy/k8s/base/rabbitmq.conf` creates one broker user per service plus the `qeue_admin` operator login, also only on an empty volume. A volume made before these users existed needs `down -v` once.

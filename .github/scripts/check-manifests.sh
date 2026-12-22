#!/usr/bin/env bash
# Renders the k8s base and both overlays and fails when one loses the shape it must have.
# Needs kubectl, yq (mikefarah) and jq on the path.
set -euo pipefail

cd "$(git rev-parse --show-toplevel)"

status=0

# Prints the check name and the reason, and marks the run failed.
fail() {
  echo "FAIL $1: $2" >&2
  status=1
}

base=$(kubectl kustomize deploy/k8s/base) || fail renderBase "kubectl kustomize failed"
local_render=$(kubectl kustomize deploy/k8s/overlays/local) || fail renderLocal "kubectl kustomize failed"
prod=$(kubectl kustomize deploy/k8s/overlays/prod) || fail renderProd "kubectl kustomize failed"

# Fails the check unless the jq expression over the array of rendered documents prints the expected value.
expect() {
  local check="$1" render="$2" expression="$3" expected="$4" actual
  actual=$(yq --output-format json <<<"$render" | jq --raw-output --slurp "$expression")

  if [[ "$actual" != "$expected" ]]; then
    fail "$check" "$expression gave '$actual', expected '$expected'"
  fi
}

# Fails the check when the pattern appears in the text.
forbid() {
  local check="$1" text="$2" pattern="$3"

  if grep -nE "$pattern" <<<"$text"; then
    fail "$check" "found $pattern"
  fi
}

check=baseRendersWithoutLocalInfra
forbid "$check" "$base" 'postgres|rabbitmq|mailpit|:local|15672|kind: Namespace|SPRING_PROFILES_ACTIVE'

check=singleWriterServicesUseRecreate
expect "$check" "$base" \
  '[.[] | select(.kind == "Deployment") | .metadata.name + "=" + (.spec.strategy.type // "RollingUpdate")] | sort | join(" ")' \
  'event-service=Recreate gateway-service=RollingUpdate identity-service=Recreate notification-worker=Recreate registration-service=Recreate web-client=RollingUpdate'

check=everyAppPodProbesANamedPort
deployments='[.[] | select(.kind == "Deployment")]'
expect "$check" "$base" \
  "$deployments"' | map(.spec.template.spec.containers[0] | [.ports[].name] as $ports
    | [.startupProbe, .readinessProbe, .livenessProbe] | map(.httpGet.port as $p | $ports | any(. == $p)) | all) | all' \
  true
expect "$check" "$base" \
  "$deployments"' | map(.spec.template.spec.containers[0].ports | any(.name == "http")) | all' true
expect "$check" "$base" \
  "$deployments"' | map(.spec.template.spec.containers[0].startupProbe.failureThreshold == 30) | all' true
expect "$check" "$base" \
  '[.[] | select(.kind == "Service") | .spec.ports[] | .targetPort == "http"] | all' true
expect "$check" "$base" \
  "$deployments"' | map(select(.metadata.name == "gateway-service" or .metadata.name == "web-client")
    | .spec.template.spec.containers[0].lifecycle.preStop.sleep.seconds > 0) | all' true
expect "$check" "$base" \
  "$deployments"' | map(select(.metadata.name != "web-client") | .spec.template.spec.containers[0].resources.limits.cpu == null) | all' \
  true
forbid "$check" "$base" 'initialDelaySeconds'

check=prodOverlayRendersWithTlsAndEgress
expect "$check" "$prod" \
  '[.[] | select(.kind == "Ingress" and .spec.tls[0].hosts[0] != null
    and .metadata.annotations["traefik.ingress.kubernetes.io/router.middlewares"] == "qeue-prod-hsts@kubernetescrd")] | length' 1
expect "$check" "$prod" '[.[] | select(.kind == "Middleware" and .spec.headers.stsSeconds > 0)] | length' 1
expect "$check" "$prod" \
  '[.[] | select(.kind == "PodDisruptionBudget" and .spec.minAvailable == 1
    and .spec.selector.matchLabels["app.kubernetes.io/name"] == "gateway-service")] | length' 1
expect "$check" "$prod" '.[] | select(.kind == "Deployment" and .metadata.name == "gateway-service") | .spec.replicas' 2
expect "$check" "$prod" \
  '[.[] | select(.kind == "ConfigMap") | .data | to_entries | .[] | select(.key | test("_DB_URL$")) | .value
    | test("sslmode=verify-full&sslrootcert=")] | length == 4 and all' true
expect "$check" "$prod" '[.[] | select(.kind == "ConfigMap" and .data.SPRING_RABBITMQ_SSL_ENABLED == "true")] | length' 4
expect "$check" "$prod" \
  '.[] | select(.kind == "ConfigMap" and (.metadata.name | test("^notification-config"))) | .data
    | .SPRING_MAIL_PORT == "587" and .SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED == "true"' true
expect "$check" "$prod" \
  '[.[] | select(.kind == "NetworkPolicy" and (.spec.policyTypes | any(. == "Egress")))
    | .spec.podSelector.matchLabels["app.kubernetes.io/name"] + "=" + ([.spec.egress[].ports[].port] | unique | join(","))]
    | sort | join(" ")' \
  'event-service=53,5432,5671 identity-service=53,5432,5671 notification-worker=53,587,5432,5671 registration-service=53,5432,5671'
expect "$check" "$prod" '[.[] | select(.kind == "Deployment") | .metadata.name] | sort | join(" ")' \
  'event-service gateway-service identity-service notification-worker registration-service web-client'
expect "$check" "$prod" \
  '[.[] | select(.kind == "ConfigMap" and (.metadata.name | test("^web-client-trusted-proxy")))
    | .data["trusted.conf"] | test("^set_real_ip_from [0-9./]+;$")] | length == 1 and all' true
expect "$check" "$prod" \
  '[.[] | select(.kind == "NetworkPolicy"
    and .spec.podSelector == {matchLabels: {"acme.cert-manager.io/http01-solver": "true"}})
    | .spec.policyTypes == ["Ingress"] and .spec.ingress == [{ports: [{port: 8089}]}]] | length == 1 and all' true
forbid "$check" "$prod" 'SPRING_PROFILES_ACTIVE'
forbid "$check" "$base$local_render$(cat web-client/*.conf)" 'Strict-Transport-Security|stsSeconds'

if [[ "$status" -eq 0 ]]; then
  echo "Manifest checks pass."
fi

exit "$status"

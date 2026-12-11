#!/usr/bin/env bash
# Fails when a file copied across services differs once the service name is replaced.
set -euo pipefail

cd "$(git rev-parse --show-toplevel)"

status=0

# Prints a copy with every spelling of its service name replaced by SVC.
normalize() {
  local svc="$1" file="$2"
  local Svc="${svc^}"
  sed -e "s/${svc}service/SVCservice/g" \
      -e "s/${Svc}Outbox/SVCOutbox/g" \
      -e "s/${Svc}RabbitConfig/SVCRabbitConfig/g" \
      -e "s/${svc}_outbox/SVC_outbox/g" "$file"
}

# Diffs one copy in every listed service against the copy in the first one.
check() {
  local tree="$1" path="$2"
  shift 2
  local first="$1" first_file
  first_file="services/${first}-service/src/${tree}/java/io/github/priyanarora/qeue/${first}service/${path//\{Svc\}/${first^}}"

  for svc in "${@:2}"; do
    local file="services/${svc}-service/src/${tree}/java/io/github/priyanarora/qeue/${svc}service/${path//\{Svc\}/${svc^}}"

    if ! diff -u --label "$first_file" --label "$file" <(normalize "$first" "$first_file") <(normalize "$svc" "$file"); then
      status=1
    fi
  done
}

# Diffs a file copied into another service's differently named package, ignoring the package line.
check_pair() {
  local first="$1" second="$2"

  if ! diff -u --label "$first" --label "$second" <(grep -v '^package ' "$first") <(grep -v '^package ' "$second"); then
    status=1
  fi
}

check main web/CurrentUser.java identity event registration
check main web/CurrentUserResolver.java identity event registration
check main web/RequestIdFilter.java identity event registration
check main web/ProblemInstanceInterceptor.java identity event registration gateway
check main outbox/{Svc}OutboxPublisher.java event registration identity
check main outbox/{Svc}OutboxMessage.java event registration identity
check main outbox/{Svc}OutboxRepository.java event registration identity
check main outbox/OutboxStatus.java event registration identity
check test LockRaces.java event registration identity
check test RabbitTestcontainersConfiguration.java event registration identity
check test BrokerReadinessIntegrationTests.java event registration identity
check test outbox/{Svc}OutboxBrokerIntegrationTests.java event registration identity
check test outbox/AsyncApiContract.java event registration identity

registration_outbox=services/registration-service/src/main/java/io/github/priyanarora/qeue/registrationservice/outbox
notification=services/notification-worker/src/main/java/io/github/priyanarora/qeue/notificationworker/notification

for message_file in RegistrationNotificationMessage.java RegistrationMessage.java CancellationReason.java; do
  check_pair "$registration_outbox/$message_file" "$notification/$message_file"
done

identity_outbox=services/identity-service/src/main/java/io/github/priyanarora/qeue/identityservice/outbox

for message_file in AccountNotificationMessage.java AccountMessage.java; do
  check_pair "$identity_outbox/$message_file" "$notification/$message_file"
done

check_pair services/registration-service/src/main/java/io/github/priyanarora/qeue/registrationservice/config/ConsumerRetry.java \
  services/notification-worker/src/main/java/io/github/priyanarora/qeue/notificationworker/config/ConsumerRetry.java

check_pair services/registration-service/src/main/java/io/github/priyanarora/qeue/registrationservice/config/RequestIdAdvice.java \
  services/notification-worker/src/main/java/io/github/priyanarora/qeue/notificationworker/config/RequestIdAdvice.java

exit "$status"

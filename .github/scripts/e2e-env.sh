#!/usr/bin/env bash
# Prints .env.example with a throwaway JWT key pair and ticket secret, for one CI run only
set -euo pipefail

keys=$(mktemp -d)
trap 'rm -rf "$keys"' EXIT

openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$keys/private.pem" 2>/dev/null
openssl pkey -in "$keys/private.pem" -pubout -out "$keys/public.pem"
private_key=$(openssl base64 -A -in "$keys/private.pem")
public_key=$(openssl base64 -A -in "$keys/public.pem")
ticket_secret=$(openssl rand -base64 48 | tr -d '\n')

sed -e "s|^IDENTITY_JWT_PRIVATE_KEY=$|IDENTITY_JWT_PRIVATE_KEY=$private_key|" \
    -e "s|^IDENTITY_JWT_PUBLIC_KEY=$|IDENTITY_JWT_PUBLIC_KEY=$public_key|" \
    -e "s|^REGISTRATION_TICKET_SECRET=$|REGISTRATION_TICKET_SECRET=$ticket_secret|" \
    "$(dirname "$0")/../../.env.example"

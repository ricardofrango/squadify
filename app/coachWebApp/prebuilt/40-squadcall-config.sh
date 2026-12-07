#!/bin/sh
# Runs at container start: the nginx image executes /docker-entrypoint.d/*.sh before nginx. It writes config.js
# from the variables below, so one image serves every environment. Set them on the Railway web service and
# restart; no rebuild (TECHNICAL_DECISIONS, the coach web app).
#   API_BASE_URL   the coach server, e.g. https://stg-coach-api.squadcallapp.com/v1. Without it, the build's address.
#   AD_CLIENT_WEB  the AdSense publisher id, e.g. ca-pub-1234567890123456. Without it, no ads load.
#   AD_TEST        "true" on staging: AdSense serves test ads only (data-adtest), so no real ad is served or clicked.
set -eu

out=/usr/share/nginx/html/config.js
config=''
# Adds one property to the object, with the comma only between properties.
add() { if [ -z "$config" ]; then config="$1"; else config="$config, $1"; fi; }

if [ -n "${API_BASE_URL:-}" ]; then
  case "$API_BASE_URL" in
    https://*|http://*) ;;
    *) echo "config.js: API_BASE_URL must start with https:// -- got '$API_BASE_URL'" >&2; exit 1 ;;
  esac
  # The value goes into a JavaScript string, so quotes, backslashes and spaces are refused.
  case "$API_BASE_URL" in
    *'"'*|*"'"*|*'\'*|*' '*|*'<'*|*'>'*)
      echo "config.js: API_BASE_URL has characters that aren't allowed" >&2; exit 1 ;;
  esac
  add "apiBaseUrl: \"$API_BASE_URL\""
else
  echo "config.js: API_BASE_URL not set, using the address built into the app"
fi

if [ -n "${AD_CLIENT_WEB:-}" ]; then
  case "$AD_CLIENT_WEB" in
    ca-pub-[0-9]*) ;;
    *) echo "config.js: AD_CLIENT_WEB must look like ca-pub-1234567890123456 -- got '$AD_CLIENT_WEB'" >&2; exit 1 ;;
  esac
  add "adClient: \"$AD_CLIENT_WEB\""
fi

case "${AD_TEST:-false}" in
  true) add "adTest: true" ;;
  false) ;;
  *) echo "config.js: AD_TEST must be true or false" >&2; exit 1 ;;
esac

printf 'window.SQUADCALL_CONFIG = { %s };\n' "$config" > "$out"
echo "config.js: written"

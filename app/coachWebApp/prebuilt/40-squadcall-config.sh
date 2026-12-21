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

# Android App Links: /.well-known/assetlinks.json says the Android app may open this host's links, so a link to
# the web app opens the installed app instead. Both variables or neither:
#   ANDROID_APP_LINK_PACKAGE  the app's package, e.g. com.sportssoftw.squadcall.coach (staging: ….coach.stg)
#   ANDROID_APP_LINK_SHA256   its signing key's SHA-256 fingerprint(s), comma-separated, as Play Console shows
#                             them (App integrity > App signing), e.g. AB:CD:…:EF (32 pairs)
# Without them no file is written and nginx answers 404, so links stay in the browser.
links=/usr/share/nginx/html/.well-known/assetlinks.json
if [ -n "${ANDROID_APP_LINK_PACKAGE:-}" ] || [ -n "${ANDROID_APP_LINK_SHA256:-}" ]; then
  if [ -z "${ANDROID_APP_LINK_PACKAGE:-}" ] || [ -z "${ANDROID_APP_LINK_SHA256:-}" ]; then
    echo "assetlinks.json: set both ANDROID_APP_LINK_PACKAGE and ANDROID_APP_LINK_SHA256, or neither" >&2; exit 1
  fi
  if ! printf '%s' "$ANDROID_APP_LINK_PACKAGE" | grep -Eq '^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$'; then
    echo "assetlinks.json: ANDROID_APP_LINK_PACKAGE isn't a package name -- got '$ANDROID_APP_LINK_PACKAGE'" >&2; exit 1
  fi
  prints=''
  old_ifs=$IFS
  IFS=','
  for fp in $ANDROID_APP_LINK_SHA256; do
    fp=$(printf '%s' "$fp" | tr -d ' ' | tr 'a-f' 'A-F')
    if ! printf '%s' "$fp" | grep -Eq '^([0-9A-F]{2}:){31}[0-9A-F]{2}$'; then
      IFS=$old_ifs
      echo "assetlinks.json: '$fp' isn't a SHA-256 fingerprint (32 hex pairs joined by colons)" >&2; exit 1
    fi
    if [ -z "$prints" ]; then prints="\"$fp\""; else prints="$prints, \"$fp\""; fi
  done
  IFS=$old_ifs
  mkdir -p "$(dirname "$links")"
  printf '[{"relation": ["delegate_permission/common.handle_all_urls"], "target": {"namespace": "android_app", "package_name": "%s", "sha256_cert_fingerprints": [%s]}}]\n' \
    "$ANDROID_APP_LINK_PACKAGE" "$prints" > "$links"
  echo "assetlinks.json: written for $ANDROID_APP_LINK_PACKAGE"
else
  rm -f "$links"
  echo "assetlinks.json: not set, no app links"
fi

#!/usr/bin/env bash
# Sets up the private signing key from the repository secrets, and says which secret is wrong if one is.
# The values are never printed: this repository's build logs are public.
#
# In:  KEYSTORE_B64, STORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD
# Out: the keystore in $RUNNER_TEMP, and the INSTAPREP_* settings the Gradle build reads in $GITHUB_ENV
set -u
bad=0
problem() { echo "::error title=$1::$2"; bad=1; }

# None of the four has spaces or line breaks in it, so any that came along with the paste are dropped.
clean() { printf '%s' "$1" | tr -d '[:space:]'; }
KEYSTORE_B64=$(clean "${KEYSTORE_B64:-}")
STORE_PASSWORD=$(clean "${STORE_PASSWORD:-}")
KEY_ALIAS=$(clean "${KEY_ALIAS:-}")
KEY_PASSWORD=$(clean "${KEY_PASSWORD:-}")
export STORE_PASSWORD KEY_PASSWORD
for v in "$STORE_PASSWORD" "$KEY_PASSWORD" "$KEY_ALIAS"; do [ -z "$v" ] || echo "::add-mask::$v"; done

[ -n "$STORE_PASSWORD" ] || problem INSTAPREP_STORE_PASSWORD "This secret is missing or empty."

STORE="$RUNNER_TEMP/instaprep.keystore"
if ! printf '%s' "$KEYSTORE_B64" | base64 -d > "$STORE" 2>/dev/null; then
  problem INSTAPREP_KEYSTORE_B64 "This isn't the text from keystore-base64.txt, or part of it is missing. Paste the whole line again."
fi
[ "$bad" = 0 ] || exit 1

opened=$(keytool -list -keystore "$STORE" -storepass:env STORE_PASSWORD 2>&1)
if [ $? -ne 0 ]; then
  if grep -qi "password was incorrect" <<< "$opened"; then
    problem INSTAPREP_STORE_PASSWORD "This password doesn't open the keystore. Paste it again from InstaPrep-signing-secrets.txt, only the part after 'Value: '."
  else
    problem INSTAPREP_KEYSTORE_B64 "The keystore is cut off or damaged. Paste the whole line from keystore-base64.txt again."
  fi
  exit 1
fi
# The keystore says which keys it has, so a mistyped name or key password doesn't have to stop the build.
has_key() { keytool -list -keystore "$STORE" -storepass:env STORE_PASSWORD -alias "$1" > /dev/null 2>&1; }
opens_key() { KEY_TRY="$1" keytool -certreq -keystore "$STORE" -storepass:env STORE_PASSWORD -alias "$KEY_ALIAS" -keypass:env KEY_TRY > /dev/null 2>&1; }

if [ -z "$KEY_ALIAS" ] || ! has_key "$KEY_ALIAS"; then
  names=$(keytool -list -keystore "$STORE" -storepass:env STORE_PASSWORD 2>/dev/null | grep -i "PrivateKeyEntry" | cut -d, -f1)
  if [ "$(grep -c . <<< "$names")" != 1 ]; then
    problem INSTAPREP_KEY_ALIAS "There's no key with this name in the keystore. It should be: instaprep"
    exit 1
  fi
  echo "::notice title=INSTAPREP_KEY_ALIAS::This secret doesn't match the keystore, so its only key was used instead. Nothing to fix."
  KEY_ALIAS="$names"
fi
# In this kind of keystore (PKCS12) the key always has the same password as the store.
if keytool -list -keystore "$STORE" -storepass:env STORE_PASSWORD 2>/dev/null | grep -qi "Keystore type: PKCS12"; then
  KEY_PASSWORD="$STORE_PASSWORD"
fi
if ! opens_key "$KEY_PASSWORD"; then
  problem INSTAPREP_KEY_PASSWORD "This password doesn't open the key. It's the same as INSTAPREP_STORE_PASSWORD; paste it again."
  exit 1
fi

{
  echo "INSTAPREP_STORE_FILE=$STORE"
  echo "INSTAPREP_STORE_PASSWORD=$STORE_PASSWORD"
  echo "INSTAPREP_KEY_ALIAS=$KEY_ALIAS"
  echo "INSTAPREP_KEY_PASSWORD=$KEY_PASSWORD"
} >> "$GITHUB_ENV"
echo "The signing key works."

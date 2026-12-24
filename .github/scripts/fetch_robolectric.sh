#!/usr/bin/env bash
# Puts the Android builds Robolectric runs on (SDK 28, 34 and 35) where it looks for them, before the unit tests start.
# Left to itself it downloads them from Maven Central inside the first test, without retrying, so one "429 Too Many
# Requests" fails every Robolectric test. This retries, falls back to Google's mirror of Maven Central, and keeps a file
# only if it matches the SHA-512 in robolectric.sha512. Update that list when Robolectric or a test's sdk changes.
# A failure here only warns: Robolectric still tries its own download.
set -uo pipefail
list="$(cd "$(dirname "$0")" && pwd)/robolectric.sha512"
path=org/robolectric/android-all-instrumented
dest="${ROBOLECTRIC_DEST:-$HOME/.m2/repository}/$path"
read -ra sources <<< "${ROBOLECTRIC_SOURCES:-https://repo1.maven.org/maven2 https://maven-central.storage-download.googleapis.com/maven2}"

matches() { echo "$2  $1" | sha512sum --check --status 2>/dev/null; }

while read -r sha file; do
  target="$dest/$file"
  mkdir -p "$(dirname "$target")"
  if matches "$target" "$sha"; then
    echo "cached   $file"
  else
    for source in "${sources[@]}"; do
      if curl -fsSL --retry 3 --retry-max-time 60 --connect-timeout 15 --max-time 300 \
          -o "$target.part" "$source/$path/$file" && matches "$target.part" "$sha"; then
        mv "$target.part" "$target"
        echo "fetched  $file from $source"
        break
      fi
      rm -f "$target.part"
      echo "::warning::Couldn't get $file from $source."
    done
  fi
  # Robolectric checks each file against the checksum saved next to it.
  if [ -f "$target" ]; then printf '%s' "$sha" > "$target.sha512"; fi
done < "$list"

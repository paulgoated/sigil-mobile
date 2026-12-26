#!/usr/bin/env bash
# Puts the Android versions that the unit tests run on where Robolectric looks for them.
# Robolectric can fetch them itself, but gives up at the first refusal, and then every test fails.
#
# The list follows the Robolectric version and the sdk = [...] of the tests, plus the newest
# Android that Robolectric knows. One that's missing here is still fetched by Robolectric.
set -euo pipefail

versions=(12-robolectric-7732740-i7 14-robolectric-10818077-i7 15-robolectric-12650502-i7)
# Google's mirror of Maven Central comes first: Maven Central itself often turns GitHub's computers away (429).
sources=(https://maven-central.storage-download.googleapis.com/maven2 https://repo1.maven.org/maven2)
name=android-all-instrumented
home=$HOME/.m2/repository/org/robolectric/$name

fetch() { # source, version, folder
  for file in "$name-$2".{pom,jar}{.sha512,}; do
    # A refusal can ask to come back in half an hour. The limits make this go on to the next source instead.
    timeout 200 curl -fsSL --retry 4 --retry-all-errors --retry-max-time 45 --connect-timeout 15 --max-time 150 -o "$3/$file" "$1/org/robolectric/$name/$2/$file" || return 1
  done
  for file in "$name-$2".{pom,jar}; do
    echo "$(cat "$3/$file.sha512")  $3/$file" | sha512sum --check --quiet || return 1
  done
}

for version in "${versions[@]}"; do
  [ -f "$home/$version/$name-$version.jar" ] && continue
  mkdir -p "$home"
  part=$(mktemp -d "$home/.part-XXXXXX")
  for source in "${sources[@]}"; do
    echo "$version from $source"
    if fetch "$source" "$version" "$part"; then
      mv "$part" "$home/$version" # all of it at once: Robolectric trusts a jar that is there
      continue 2
    fi
  done
  echo "::error::Could not download $name $version from Maven. This is not about the code: run the job again later."
  exit 1
done

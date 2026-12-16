#!/usr/bin/env bash
# Builds and tests the project against every supported Kotlin release (what the CI matrix runs, see
# .github/workflows/build.yml) and prints one line per release.
#
# Usage:
#   scripts/test-all-versions.sh              # every release in gradle/kotlin-versions.txt
#   scripts/test-all-versions.sh 2.3.21 2.5.0 # a subset
#
# Failing builds keep their Gradle output in build/test-all-versions/<version>.log.

set -uo pipefail
cd "$(dirname "$0")/.."

if [[ $# -gt 0 ]]; then
  versions=("$@")
else
  read -r -a versions <<< "$(tr '\n' ' ' < gradle/kotlin-versions.txt)"
fi

log_dir=build/test-all-versions
mkdir -p "$log_dir"

failed=()
for version in "${versions[@]}"; do
  printf 'Kotlin %-8s ' "$version"
  # --no-daemon and the in-process compiler: every release otherwise starts its own Kotlin daemon, which idles for
  # two hours, and grows the shared Gradle daemon by another Kotlin Gradle plugin. Across the whole list that
  # outgrows the machine's memory, so each build's JVM exits with it.
  if ./gradlew build -PkotlinVersion="$version" --continue \
      --no-daemon -Pkotlin.compiler.execution.strategy=in-process \
      > "$log_dir/$version.log" 2>&1; then
    echo "PASS"
    rm -f "$log_dir/$version.log"
  else
    echo "FAIL  ($log_dir/$version.log)"
    failed+=("$version")
  fi
done

echo
if [[ ${#failed[@]} -eq 0 ]]; then
  echo "All ${#versions[@]} Kotlin releases passed."
else
  echo "Failed: ${failed[*]}"
  exit 1
fi

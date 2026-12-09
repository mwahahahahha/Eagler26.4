#!/usr/bin/env bash
# Run Gradle with a memory plan that matches this machine.
#
# The plan comes from tools/build/plan-memory.mjs, which reads MemAvailable and
# the CPU count. Explicit command-line flags still win, so an operator can always
# override the plan:
#
#   tools/build/gradlew-adaptive.sh -PeaglerJavacHeap=3g :game:compileJava
#
# This wrapper deliberately does not enable the WebAssembly link on small hosts:
# the linker needs its own 8-12.5 GiB JVM and refuses to start without it.
set -euo pipefail

here="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
repo="$(cd -- "$here/../.." && pwd -P)"

plan_json="$(node "$here/plan-memory.mjs" --json)"
read_json() {
  node -e "process.stdout.write(String(JSON.parse(process.argv[1])[process.argv[2]]))" "$plan_json" "$1"
}

daemon_heap="$(read_json daemonHeapMiB)"
javac_heap="$(read_json javacHeapMiB)"
workers="$(read_json workers)"
parallel="$(read_json parallel)"

args=(
  "-Dorg.gradle.jvmargs=-Xmx${daemon_heap}m -Xss8m -XX:MaxMetaspaceSize=768m -XX:+UseG1GC"
  "-PeaglerJavacHeap=${javac_heap}m"
  "--max-workers=${workers}"
)
if [ "$parallel" = "true" ]; then
  args+=("-Dorg.gradle.parallel=true")
fi

# Hand the link budget to the standalone linkers when this machine can host one.
# They read these variables directly and refuse a value below 8192 MiB.
link_heap="$(read_json linkHeapMiB)"
if [ "$link_heap" != "null" ]; then
  export EAGLER_LINK_HEAP_MIB="$link_heap"
  export EAGLER_SERVER_LINK_HEAP_MIB="$link_heap"
  echo "[gradlew-adaptive] link heap=${link_heap}m" >&2
fi

echo "[gradlew-adaptive] daemon=${daemon_heap}m javac=${javac_heap}m workers=${workers} parallel=${parallel}" >&2
exec "$repo/gradlew" "${args[@]}" "$@"

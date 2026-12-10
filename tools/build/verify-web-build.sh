#!/usr/bin/env bash
# Verify the generated browser build before it is uploaded.
#
# Checks the WebAssembly images, the hosted launcher and (when present) the
# standalone HTML. Every check is a fact about the files on disk: magic bytes,
# sizes, and the references the launcher makes. It does not start a browser.
set -euo pipefail

repo="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd -P)"
web="$repo/target_teavm_wasm_gc/build/web"
client="$repo/target_teavm_wasm_gc/build/generated/teavm/wasm-gc/classes.wasm"
mesh="$repo/target_teavm_wasm_gc_mesh/build/generated/teavm/wasm-gc/mesh-worker.wasm"
server="$repo/target_teavm_wasm_gc_server/build/generated/teavm/wasm-gc/server-worker.wasm"
fail=0

note() { printf '  %s\n' "$1"; }
ok() { printf 'OK   %s\n' "$1"; }
bad() { printf 'FAIL %s\n' "$1"; fail=1; }

require_file() {
  local file="$1" minimum="$2" label="$3"
  if [ ! -s "$file" ]; then
    bad "$label is missing or empty: ${file#"$repo"/}"
    return
  fi
  local size
  size="$(stat -c '%s' "$file")"
  if [ "$size" -lt "$minimum" ]; then
    bad "$label is only $size bytes (expected at least $minimum): ${file#"$repo"/}"
    return
  fi
  ok "$label: $size bytes"
}

require_wasm() {
  local file="$1" label="$2" maximum="$3"
  require_file "$file" 1000 "$label"
  [ -s "$file" ] || return
  local magic
  magic="$(head -c 4 "$file" | od -An -tx1 | tr -d ' \n')"
  if [ "$magic" != "0061736d" ]; then
    bad "$label does not start with the WebAssembly magic: $magic"
    return
  fi
  if [ "$maximum" -gt 0 ]; then
    local size
    size="$(stat -c '%s' "$file")"
    if [ "$size" -gt "$maximum" ]; then
      bad "$label is $size bytes, above the release limit of $maximum (debug name section not stripped?)"
    fi
  fi
}

printf 'WebAssembly images\n'
# The release client is capped at 130 MB by build-single-html.js; mesh and
# server images are smaller than that by a wide margin. TEMPORARY: the boot
# crash diagnosis build keeps the ~41 MB wasm name section, so the cap is
# raised until the crash is fixed and the release link is restored.
require_wasm "$client" "client classes.wasm" 200000000
require_wasm "$mesh" "mesh worker" 0
require_wasm "$server" "integrated server worker" 0

printf 'Hosted launcher\n'
require_file "$web/index.html" 1000 "launcher index.html"
if [ -s "$web/index.html" ]; then
  for name in classes.wasm mesh-worker.wasm server-worker.wasm classes.wasm-runtime.js worker-bootstrap.js; do
    if grep -q "$name" "$web/index.html"; then
      note "index.html references $name"
    else
      bad "index.html does not reference $name"
    fi
  done
  if grep -q "__EAGLER_BUILD_ID__" "$web/index.html"; then
    bad "index.html still contains the __EAGLER_BUILD_ID__ placeholder"
  fi
fi
for name in classes.wasm mesh-worker.wasm server-worker.wasm classes.wasm-runtime.js worker-bootstrap.js; do
  if [ -e "$web/$name" ]; then ok "web/$name present"; else bad "web/$name missing"; fi
done

printf 'Audio packs (optional in source workspaces)\n'
for name in assets.epk sounds.epk; do
  if [ -s "$web/$name" ]; then
    ok "web/$name: $(stat -c '%s' "$web/$name") bytes"
  elif [ "$name" = "sounds.epk" ]; then
    # assetsURI entries are mandatory at boot. deploy_wasm_web.sh must have
    # removed the entry when the archive is absent, or the client aborts startup.
    if [ -s "$web/index.html" ] && grep -q 'sounds\.epk' "$web/index.html"; then
      bad "web/sounds.epk is absent but index.html still requests it (boot will fail)"
    else
      note "web/sounds.epk absent - audio is disabled and the launcher entry was removed"
    fi
  else
    note "web/$name absent - the client cannot load resources"
  fi
done

printf 'Standalone HTML (optional)\n'
found=0
for html in "$repo"/eaglercraft-*.html; do
  [ -f "$html" ] || continue
  found=1
  require_file "$html" 1000000 "standalone $(basename "$html")"
  if grep -q "eag-inline-wasm-br" "$html"; then
    ok "standalone HTML embeds the Wasm payload"
  else
    bad "standalone HTML has no embedded Wasm payload"
  fi
done
if [ "$found" = 0 ]; then
  note "no standalone eaglercraft-*.html in the repository root"
fi

if [ "$fail" != 0 ]; then
  printf '\nverification failed\n' >&2
  exit 1
fi
printf '\nverification passed\n'

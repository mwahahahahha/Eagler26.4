#!/usr/bin/env python3
"""Make a hostable bundle of the browser build for static site hosting.

Static hosts limit one asset to 25 MiB. The client wasm is larger, so split it
into parts and load the parts from the page. The page joins the parts into one
blob and compiles that blob.

Usage: make-site-bundle.py <build/web dir> <out dir>
"""
import os
import re
import shutil
import sys

CHUNK = 24 * 1024 * 1024
KEEP = [
    "index.html",
    "classes.wasm-runtime.js",
    "worker-bootstrap.js",
    "favicon.png",
    "assets.epk",
    "mesh-worker.wasm",
]


def split_wasm(src, out, build_id, prefix="classes.wasm"):
    names = []
    with open(src, "rb") as f:
        index = 0
        while True:
            data = f.read(CHUNK)
            if not data:
                break
            name = "%s.%d?v=%s" % (prefix, index, build_id)
            with open(os.path.join(out, name.split("?")[0]), "wb") as part:
                part.write(data)
            names.append(name)
            index += 1
    return names


def main():
    if len(sys.argv) != 3:
        print(__doc__)
        return 1
    web = sys.argv[1]
    out = sys.argv[2]
    # The Sites manifest serves the contents of "assets", so every game file
    # must sit inside it. Files left at the bundle root are never uploaded.
    site = os.path.join(out, "assets")
    os.makedirs(site, exist_ok=True)

    html = open(os.path.join(web, "index.html"), encoding="utf-8").read()
    html = html.replace("Eaglercraft 26.4", "Educated")
    html = html.replace("Loading Educated…", "Loading 26.4…")
    # Run the integrated server in its Web Worker: the shared-heap fallback needs
    # Netty local channels that the wasm build does not have.
    html = html.replace("singleThreadMode: true", "singleThreadMode: false")
    html = html.replace("serverWorker: false", "serverWorker: true")
    html = html.replace('serverWorker: window.location.search.indexOf("singlethread") < 0',
                        "serverWorker: true")
    match = re.search(r'classes\.wasm\?v=([0-9a-f]+)', html)
    if not match:
        print("no build id in index.html")
        return 1
    build_id = match.group(1)

    for name in KEEP:
        shutil.copy2(os.path.join(web, name), os.path.join(site, name))

    lang_src = os.path.join(web, "lang")
    if os.path.isdir(lang_src):
        shutil.copytree(lang_src, os.path.join(site, "lang"), dirs_exist_ok=True)

    chunks = split_wasm(os.path.join(web, "classes.wasm"), site, build_id)
    server_wasm = os.path.join(web, "server-worker.wasm")
    server_chunks = split_wasm(server_wasm, site, build_id, "server-worker.wasm") if os.path.isfile(server_wasm) else []

    # One asset must stay below the host's 25 MiB limit, so both wasm images are
    # split. The page joins each image and compiles it once.
    html = re.sub(r'\s*<link rel="preload" href="classes\.wasm\?v=[0-9a-f]+"[^>]*/>', "", html)
    html = re.sub(r'\s*<link rel="preload" href="server-worker\.wasm\?v=[0-9a-f]+"[^>]*/>', "", html)

    loader = (
        "<script>\n"
        "\t\twindow.__eaglerClientWasmChunks = %r;\n"
        "\t\twindow.__eaglerLoadClientWasm = function () {\n"
        "\t\t\tif (window.__eaglerWasmURL) return Promise.resolve(window.__eaglerWasmURL);\n"
        "\t\t\tif (window.__eaglerWasmURLPromise) return window.__eaglerWasmURLPromise;\n"
        "\t\t\twindow.__eaglerWasmURLPromise = (async function () {\n"
        "\t\t\t\tvar parts = [];\n"
        "\t\t\t\tfor (var i = 0; i < window.__eaglerClientWasmChunks.length; ++i) {\n"
        "\t\t\t\t\tvar name = window.__eaglerClientWasmChunks[i];\n"
        "\t\t\t\t\tvar resp = await fetch(name, { cache: \"force-cache\" });\n"
        "\t\t\t\t\tif (!resp.ok) throw new Error(\"part \" + name + \" failed: HTTP \" + resp.status);\n"
        "\t\t\t\t\tvar buf = await resp.arrayBuffer();\n"
        "\t\t\t\t\twindow.__log.push(\"L:[shell] fetched \" + name.split(\"?\")[0] + \" \" + buf.byteLength + \" bytes\");\n"
        "\t\t\t\t\tparts.push(buf);\n"
        "\t\t\t\t}\n"
        "\t\t\t\tvar blob = new Blob(parts, { type: \"application/wasm\" });\n"
        "\t\t\t\twindow.__eaglerClientWasmBytes = blob.size;\n"
        "\t\t\t\twindow.__eaglerWasmURL = URL.createObjectURL(blob);\n"
        "\t\t\t\treturn window.__eaglerWasmURL;\n"
        "\t\t\t})();\n"
        "\t\t\treturn window.__eaglerWasmURLPromise;\n"
        "\t\t};\n"
        "\t</script>\n"
    ) % (chunks,)
    loader += (
        "<script>\n"
        "\t\twindow.__eaglerServerWasmChunks = %r;\n"
        "\t\twindow.__eaglerLoadServerWasm = function () {\n"
        "\t\t\tif (window.__eaglerServerWasmURL) return Promise.resolve(window.__eaglerServerWasmURL);\n"
        "\t\t\tif (window.__eaglerServerWasmURLPromise) return window.__eaglerServerWasmURLPromise;\n"
        "\t\t\twindow.__eaglerServerWasmURLPromise = (async function () {\n"
        "\t\t\t\tvar parts = [];\n"
        "\t\t\t\tfor (var i = 0; i < window.__eaglerServerWasmChunks.length; ++i) {\n"
        "\t\t\t\t\tvar name = window.__eaglerServerWasmChunks[i];\n"
        "\t\t\t\t\tvar resp = await fetch(name, { cache: \"force-cache\" });\n"
        "\t\t\t\t\tif (!resp.ok) throw new Error(\"part \" + name + \" failed: HTTP \" + resp.status);\n"
        "\t\t\t\t\tparts.push(await resp.arrayBuffer());\n"
        "\t\t\t\t}\n"
        "\t\t\t\tvar blob = new Blob(parts, { type: \"application/wasm\" });\n"
        "\t\t\t\twindow.__eaglerServerWasmURL = URL.createObjectURL(blob);\n"
        "\t\t\t\treturn window.__eaglerServerWasmURL;\n"
        "\t\t\t})();\n"
        "\t\t\treturn window.__eaglerServerWasmURLPromise;\n"
        "\t\t};\n"
        "\t</script>\n"
    ) % (server_chunks,)
    html = html.replace('\t<script type="module">', loader + '\t<script type="module">', 1)

    html = html.replace('fetch("server-worker.wasm?v=%s")' % build_id,
                        'fetch(await window.__eaglerLoadServerWasm())')

    old_compile = 'WebAssembly.compileStreaming(fetch("classes.wasm?v=%s"), { builtins: ["js-string"] })' % build_id
    new_compile = 'WebAssembly.compileStreaming(fetch(await window.__eaglerLoadClientWasm()), { builtins: ["js-string"] })'
    if old_compile not in html:
        print("compile call not found")
        return 1
    html = html.replace(old_compile, new_compile)

    old_fetch = 'const resp = await fetch("classes.wasm?v=%s");' % build_id
    if old_fetch not in html:
        print("byte fetch call not found")
        return 1
    html = html.replace(old_fetch, 'const resp = await fetch(await window.__eaglerLoadClientWasm());')

    old_load = 'TeaVM.wasmGC.load("classes.wasm?v=%s", ' % build_id
    if old_load not in html:
        print("teavm load call not found")
        return 1
    html = html.replace(old_load, 'TeaVM.wasmGC.load(await window.__eaglerLoadClientWasm(), ')

    if "classes.wasm?v=" in html:
        print("leftover classes.wasm reference")
        return 1

    open(os.path.join(site, "index.html"), "w", encoding="utf-8").write(html)
    print("wrote", out, "chunks:", len(chunks), "total bytes:", os.path.getsize(os.path.join(out, "classes.wasm.0")) * (len(chunks) - 1) + os.path.getsize(os.path.join(out, "classes.wasm.%d" % (len(chunks) - 1))))
    return 0


if __name__ == "__main__":
    sys.exit(main())

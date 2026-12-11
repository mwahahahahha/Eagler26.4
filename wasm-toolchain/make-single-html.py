#!/usr/bin/env python3
"""Build one self-contained HTML file from a browser build.

All game files are gzip-compressed, base64-encoded into the page and inflated
with DecompressionStream before the game starts. A small fetch hook answers
every request for a game file from the inflated table, so the page runs from a
file:// URL with no server and no extra files.

The page runs the single-thread integrated server: the single-file build has no
separate server-worker image, and a blob worker on file:// cannot read
page-owned assets.

Usage: make-single-html.py <build/web dir> <out.html>
"""
import base64
import gzip
import os
import re
import sys

TEXT_FILES = ("classes.wasm-runtime.js", "worker-bootstrap.js")
KEEP = [
    "classes.wasm",
    "mesh-worker.wasm",
    "assets.epk",
    "classes.wasm-runtime.js",
    "worker-bootstrap.js",
    "favicon.png",
]
ASSET_DIRS = ["lang"]

HOOK = r"""
<script>
(function () {
	var PACKED = __PACKED__;
	var files = window.__eaglerFiles = {};
	function bytesOf(b64) {
		var bin = atob(b64);
		var out = new Uint8Array(bin.length);
		for (var i = 0; i < bin.length; ++i) out[i] = bin.charCodeAt(i);
		return out;
	}
	function inflate(name) {
		return new Promise(function (resolve, reject) {
			var raw = bytesOf(PACKED[name]);
			if (typeof DecompressionStream === "undefined") {
				reject(new Error("This browser cannot decompress the game file. Use a newer Chrome, Edge or Firefox."));
				return;
			}
			var stream = new Blob([raw]).stream().pipeThrough(new DecompressionStream("gzip"));
			new Response(stream).arrayBuffer().then(function (buf) {
				files[name] = new Uint8Array(buf);
				resolve();
			}, reject);
		});
	}
	var names = Object.keys(PACKED);
	window.__eaglerReady = Promise.all(names.map(function (n) { return inflate(n); }));

	var base = location.href.replace(/[?#].*$/, "").replace(/[^/]*$/, "");
	function keyOf(url) {
		if (typeof url !== "string") return null;
		if (/^(blob|data):/.test(url)) return null;
		var abs;
		try { abs = new URL(url, location.href).href; } catch (e) { return null; }
		abs = abs.replace(/[?#].*$/, "");
		if (abs.indexOf(base) !== 0) return null;
		return abs.substring(base.length);
	}
	// XHR to a blob: URL works from file:// pages, so point local requests at
	// one and let the browser deliver a normal response.
	var blobURLs = {};
	function blobURLFor(name) {
		if (!blobURLs[name]) {
			blobURLs[name] = URL.createObjectURL(new Blob([files[name]], {
				type: /\.wasm$/.test(name) ? "application/wasm" : "application/octet-stream"
			}));
		}
		return blobURLs[name];
	}
	var realOpen = XMLHttpRequest.prototype.open;
	XMLHttpRequest.prototype.open = function (method, url) {
		var name = keyOf(url);
		if (name !== null && files[name]) {
			var args = Array.prototype.slice.call(arguments);
			args[1] = blobURLFor(name);
			return realOpen.apply(this, args);
		}
		return realOpen.apply(this, arguments);
	};
	var realFetch = window.fetch ? window.fetch.bind(window) : null;
	window.fetch = function (input, init) {
		var url = (input && input.url) ? input.url : String(input);
		var name = keyOf(url);
		var data = name !== null ? files[name] : null;
		if (!data || (init && init.method && String(init.method).toUpperCase() !== "GET")) {
			return realFetch ? realFetch(input, init) : Promise.reject(new Error("no network"));
		}
		var headers = new Headers();
		headers.set("Content-Type", /\.wasm$/.test(name) ? "application/wasm"
			: /\.json$/.test(name) ? "application/json" : "application/octet-stream");
		headers.set("Content-Length", String(data.length));
		var resp = new Response(data, { status: 200, statusText: "OK", headers: headers });
		Object.defineProperty(resp, "url", { value: url });
		return Promise.resolve(resp);
	};
})();
</script>
"""

START = r"""
<script>
(async function () {
	try {
		await window.__eaglerReady;
		var icon = window.__eaglerFiles["favicon.png"];
		if (icon) {
			var link = document.createElement("link");
			link.rel = "icon";
			link.type = "image/png";
			link.href = URL.createObjectURL(new Blob([icon], { type: "image/png" }));
			document.head.appendChild(link);
		}
		var runtime = new TextDecoder().decode(window.__eaglerFiles["classes.wasm-runtime.js"]);
		var runtimeURL = URL.createObjectURL(new Blob([runtime], { type: "text/javascript" }));
		window.__eaglerLocalRuntimeURL = runtimeURL;
		await new Promise(function (resolve, reject) {
			var s = document.createElement("script");
			s.src = runtimeURL;
			s.onload = resolve;
			s.onerror = function () { reject(new Error("The game runtime script did not start.")); };
			document.head.appendChild(s);
		});
		var body = __BODY__;
		var start = new Function("return (async function () {\n" + body + "\n})()");
		await start();
	} catch (e) {
		console.error("single-file boot failed", e);
		var st = document.getElementById("boot_status") || document.body;
		st.textContent = "The game could not start: " + (e && e.message ? e.message : e);
	}
})();
</script>
"""


def main():
    if len(sys.argv) != 3:
        print(__doc__)
        return 1
    web = sys.argv[1]
    out = sys.argv[2]

    html = open(os.path.join(web, "index.html"), encoding="utf-8").read()
    html = html.replace("Eaglercraft 26.4", "Educated")
    match = re.search(r"classes\.wasm\?v=([0-9a-f]+)", html)
    if not match:
        print("no build id in index.html")
        return 1
    build_id = match.group(1)

    html = re.sub(r'\s*<link rel="preload"[^>]*/>', "", html)
    html = re.sub(r'\s*<link rel="modulepreload"[^>]*/>', "", html)
    html = re.sub(r"\s*<script type=\"text/javascript\" src=\"classes\.wasm-runtime\.js[^\"]*\"></script>", "", html)

    # The server worker image is not in this file. Keep the server on this thread.
    html = re.sub(r"serverWorker:\s*window\.location\.search\.indexOf\(\"singlethread\"\)\s*<\s*0",
                  "serverWorker: false", html)
    html = re.sub(r"singleThreadMode:\s*false", "singleThreadMode: true", html)

    # Inline the shared worker bootstrap where its script tag was.
    bootstrap = open(os.path.join(web, "worker-bootstrap.js"), encoding="utf-8").read()
    html = re.sub(r'\s*<script type="text/javascript" src="worker-bootstrap\.js[^\"]*\"></script>',
                  lambda m: "\n<script>\n" + bootstrap + "\n</script>", html)

    start = html.find('<script type="module">')
    end = html.find("</script>", start)
    if start < 0 or end < 0:
        print("module script not found")
        return 1
    body = html[start + len('<script type="module">'):end]
    html = html[:start] + html[end + len("</script>"):]

    body = body.replace("?v=" + build_id, "")
    body = re.sub(
        r'WebAssembly\.compileStreaming\(\s*fetch\("([^"?]+)"\)\s*,\s*\{ builtins: \["js-string"\] \}\s*\)',
        r'WebAssembly.compile(await (await fetch("\1")).arrayBuffer(), { builtins: ["js-string"] })',
        body,
    )
    body = body.replace('new URL("classes.wasm-runtime.js", location.href).href',
                        "window.__eaglerLocalRuntimeURL")
    body = body.replace("</script", "<\\/script")

    files = list(KEEP)
    for folder in ASSET_DIRS:
        src_dir = os.path.join(web, folder)
        if not os.path.isdir(src_dir):
            continue
        for root, _dirs, names in os.walk(src_dir):
            for name in sorted(names):
                rel = os.path.relpath(os.path.join(root, name), web).replace(os.sep, "/")
                files.append(rel)

    total = 0
    packed = []
    for rel in files:
        path = os.path.join(web, rel)
        if not os.path.isfile(path):
            print("skip missing", rel)
            continue
        with open(path, "rb") as f:
            raw = f.read()
        with open(path, "rb") as f:
            compressed = gzip.compress(f.read(), 9, mtime=0)
        total += len(raw)
        packed.append('"%s":"%s"' % (rel, base64.b64encode(compressed).decode("ascii")))
        print("embed %-28s %10d -> %10d" % (rel, len(raw), len(compressed)))

    hook = HOOK.replace("__PACKED__", "{" + ",".join(packed) + "}")
    html = html.replace("<head>", "<head>\n" + hook, 1)

    body = body.replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
    body_json = ('"' + body.replace("\\", "\\\\").replace('"', '\\"')
                .replace("\r", "\\r").replace("\n", "\\n") + '"')
    html = html.replace("</body>", START.replace("__BODY__", body_json) + "\n</body>", 1)

    with open(out, "w", encoding="utf-8") as f:
        f.write(html)
    print("wrote", out, os.path.getsize(out), "bytes from", total, "raw bytes")
    return 0


if __name__ == "__main__":
    sys.exit(main())

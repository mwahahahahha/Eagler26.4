#!/usr/bin/env python3
"""Build one self-contained HTML file from a browser build (offline test).

The wasm modules, runtime JS, assets and language files are base64-encoded into
the page. A small hook answers every fetch() and XHR for a local file, so the
page runs from a file:// URL with no server.

Usage: make-single-file.py <build/web dir> <out.html>

Note: the wasm assets make the file large (about 420 MB). The page skips the
inline module script of the build and runs its own copy, because a file://
page cannot load a module script. The runtime JS is written out at the same
place, so the workers still get a script URL.
"""
import base64
import os
import re
import sys

ASSETS = [
    "mesh-worker.wasm",
    "server-worker.wasm",
    "assets.epk",
]
ASSET_DIRS = ["lang"]

# The page gets one local hook before the build's own scripts. It takes the
# place of the network: fetch, XHR and response helpers read from a table.
HOOK = r"""
<script>
(function () {
	var files = window.__eaglerLocalFiles || {};
	var base = location.href.replace(/[?#].*$/, "").replace(/[^/]*$/, "");
	function key(url) {
		if (typeof url !== "string") return null;
		if (url.indexOf("blob:") === 0 || url.indexOf("data:") === 0) return null;
		var abs = url;
		try { abs = new URL(url, base).href; } catch (e) { return null; }
		return abs.replace(/[?#].*$/, "").replace(base, m => m);
	}
	function lookup(url) {
		var k = key(url);
		if (k === null) return null;
		var rel = k.indexOf(base) === 0 ? k.substring(base.length) : k;
		if (Object.prototype.hasOwnProperty.call(files, rel)) return files[rel];
		return null;
	}
	function bytesOf(b64) {
		var bin = atob(b64);
		var out = new Uint8Array(bin.length);
		for (var i = 0; i < bin.length; ++i) out[i] = bin.charCodeAt(i);
		return out;
	}
	window.__eaglerLocalLookup = lookup;
	window.__eaglerLocalBytes = bytesOf;

	// The runtime JS is stored as text: a blob URL keeps script URL semantics.
	(function () {
		var src = files["classes.wasm-runtime.js"];
		if (typeof src === "string") {
			try {
				window.__eaglerLocalRuntimeURL = URL.createObjectURL(
					new Blob([atob(src)], { type: "text/javascript" }));
			} catch (e) {}
		}
	})();

	var realFetch = window.fetch ? window.fetch.bind(window) : null;
	window.fetch = function (input, init) {
		var url = (input && input.url) ? input.url : String(input);
		var hit = lookup(url);
		if (hit === null || (init && init.method && String(init.method).toUpperCase() !== "GET")) {
			return realFetch ? realFetch(input, init) : Promise.reject(new Error("no network"));
		}
		var body = bytesOf(hit);
		var headers = new Headers();
		headers.set("Content-Type", /\.wasm$/.test(url) ? "application/wasm" : "application/octet-stream");
		headers.set("Content-Length", String(body.length));
		var resp = new Response(body, { status: 200, statusText: "OK", headers: headers });
		Object.defineProperty(resp, "url", { value: url });
		return Promise.resolve(resp);
	};

	var realOpen = XMLHttpRequest.prototype.open;
	XMLHttpRequest.prototype.open = function (method, url) {
		this.__eaglerLocalURL = url;
		return realOpen.apply(this, arguments);
	};
	var realSend = XMLHttpRequest.prototype.send;
	XMLHttpRequest.prototype.send = function () {
		var hit = lookup(this.__eaglerLocalURL);
		if (hit === null) return realSend.apply(this, arguments);
		var body = bytesOf(hit);
		var self = this;
		Object.defineProperty(self, "readyState", { value: 4, configurable: true });
		Object.defineProperty(self, "status", { value: 200, configurable: true });
		Object.defineProperty(self, "responseText", { value: new TextDecoder().decode(body), configurable: true });
		Object.defineProperty(self, "response", { value: body.buffer, configurable: true });
		setTimeout(function () {
			if (self.onreadystatechange) self.onreadystatechange();
			if (self.onload) self.onload();
			if (self.__eaglerOnLoad) self.__eaglerOnLoad();
		}, 0);
	};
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
    match = re.search(r"classes\.wasm\?v=([0-9a-f]+)", html)
    if not match:
        print("no build id in index.html")
        return 1
    build_id = match.group(1)

    # Drop preload links: the local hook serves the files, preload is useless.
    html = re.sub(r'\s*<link rel="preload"[^>]*/>', "", html)
    html = re.sub(r'\s*<link rel="modulepreload"[^>]*/>', "", html)

    # No full server image: the client reuses the full image for the server worker.
    html = html.replace("serverModulePromise = true ?", "serverModulePromise = false ?")

    # Read the wasm from the local table as bytes. The builtins option of
    # compileStreaming is not available in all browsers; compile() takes it.
    for name in ("mesh-worker.wasm", "server-worker.wasm", "classes.wasm"):
        old_stream = (
            'WebAssembly.compileStreaming(fetch("%s?v=%s"), { builtins: ["js-string"] })' % (name, build_id)
        )
        new_stream = (
            'WebAssembly.compile(await fetch("%s?v=%s").then(function (r) { return r.arrayBuffer(); }), { builtins: ["js-string"] })'
            % (name, build_id)
        )
        if old_stream in html:
            html = html.replace(old_stream, new_stream)
        html = re.sub(
            r'WebAssembly\.compileStreaming\(fetch\("\?v=%s"\)[^)]*\)' % re.escape(build_id),
            "",
            html,
        )
    html = html.replace(
        'fetch("mesh-worker.wasm?v=%s")' % build_id,
        'fetch("mesh-worker.wasm")',
    )
    html = html.replace(
        'fetch("server-worker.wasm?v=%s")' % build_id,
        'fetch("server-worker.wasm")',
    )
    html = html.replace('fetch("classes.wasm?v=%s")' % build_id, 'fetch("classes.wasm")')
    html = html.replace('fetch(await window.__eaglerLoadClientWasm())', 'fetch("classes.wasm")')
    html = html.replace(
        'TeaVM.wasmGC.load("classes.wasm?v=%s"' % build_id,
        'TeaVM.wasmGC.load("classes.wasm"',
    )

    # Assets and language files by plain path.
    html = html.replace('"assets.epk?v=%s"' % build_id, '"assets.epk"')
    html = re.sub(r'(classes\.wasm-runtime\.js)\?v=[0-9a-f]+', r"\1", html)
    html = re.sub(r'(worker-bootstrap\.js)\?v=[0-9a-f]+', r"\1", html)

    if '?v=' + build_id in html:
        print("leftover versioned reference")
        return 1

    table = {}
    files = [name for name in ASSETS]
    for folder in ASSET_DIRS:
        src_dir = os.path.join(web, folder)
        if not os.path.isdir(src_dir):
            continue
        for root, _dirs, names in os.walk(src_dir):
            for name in names:
                rel = os.path.relpath(os.path.join(root, name), web).replace(os.sep, "/")
                files.append(rel)
    # The page script itself also needs its two runtime files.
    files += ["classes.wasm-runtime.js", "worker-bootstrap.js"]

    total = 0
    parts = []
    for rel in files:
        with open(os.path.join(web, rel), "rb") as f:
            data = f.read()
        total += len(data)
        parts.append('"%s":"%s"' % (rel, base64.b64encode(data).decode("ascii")))
        print("embed", rel, len(data))

    hook = HOOK.replace(
        'var files = window.__eaglerLocalFiles || {};',
        "var files = {" + ",".join(parts) + "};",
    )
    # The hook goes first: it must exist before the build scripts run.
    html = html.replace("<head>", "<head>\n" + hook, 1)

    # Take the module body out of the page and put it after the hook, without
    # type="module": a module script does not run from a file:// URL.
    start = html.find('<script type="module">')
    end = html.find("</script>", start)
    if start < 0 or end < 0:
        print("module script not found")
        return 1
    body = html[start + len('<script type="module">') : end]
    html = html[:start] + html[end + len("</script>") :]
    inline = "<script type=\"text/javascript\">" + body + "</script>"
    html = html.replace(
        '<script type="text/javascript" src="classes.wasm-runtime.js"></script>',
        '<script type="text/javascript" src="classes.wasm-runtime.js"></script>\n'
        '<script type="text/javascript">if (window.__eaglerLocalRuntimeURL) { document.write("<scr" + "ipt type=\'text/javascript\' src=\'" + window.__eaglerLocalRuntimeURL + "\'></scr" + "ipt>"); }</script>\n'
        + inline,
        1,
    )

    with open(out, "w", encoding="utf-8") as f:
        f.write(html)
    print("wrote", out, os.path.getsize(out), "bytes from", total, "asset bytes")
    return 0


if __name__ == "__main__":
    sys.exit(main())

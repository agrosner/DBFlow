import { chromium, firefox, webkit } from "playwright";
import { createServer } from "node:http";
import { readFile, readdir } from "node:fs/promises";
import { basename, join } from "node:path";

const schema = (await readFile("../../tests/build/web-schema/SimpleModel.sql", "utf8"))
    .replaceAll("&", "&amp;").replaceAll("<", "&lt;");

const serve = async target => {
    const root = "build/kotlin-webpack/" + target + "/developmentExecutable";
    const files = await readdir(root);
    const bundle = files.find(f => f === "dbflow-browser.js") ?? files.find(f => f.endsWith(".js"));
    if (!bundle) throw Error("Missing browser bundle in " + files.join(", "));
    const server = createServer(async (request, response) => {
        const {pathname} = new URL(request.url, "http://localhost");
        response.setHeader("Cache-Control", "no-store");
        try {
            if (pathname === "/") {
                response.setHeader("Content-Type", "text/html");
                response.end(`<!doctype html><title>running</title><pre hidden id="schema">${schema}</pre><script type="module" src="/${bundle}"></script>`);
                return;
            }
            const name = basename(pathname);
            const dir = pathname.startsWith("/sqlite/") ? "node_modules/@sqlite.org/sqlite-wasm/dist"
                : name === "dbflow-worker.js" ? "." : root;
            response.setHeader("Content-Type", name.endsWith(".wasm") ? "application/wasm" : "text/javascript");
            const bytes = await readFile(join(dir, name));
            if (name === "dbflow-worker.js" && server.denyStorage) {
                response.end('Object.defineProperty(navigator, "storage", {value: undefined});\n' + bytes);
            } else {
                response.end(bytes);
            }
        } catch {
            response.writeHead(404).end();
        }
    });
    await new Promise(resolve => server.listen(0, "127.0.0.1", resolve));
    return server;
};

let failed = false;
for (const target of ["js", "wasmJs"]) {
    const server = await serve(target);
    try {
        for (const engine of [chromium, firefox, webkit]) {
            const browser = await engine.launch();
            try {
                const page = await browser.newPage();
                page.on("pageerror", error => console.error(error.message));
                page.on("requestfailed", request => console.error(request.url(), request.failure()));
                page.on("console", message => console.log(message.text()));
                for (const test of ["memory", "persistent", "persistent-reload", "storage-denied"]) {
                    console.log(target, engine.name(), test);
                    server.denyStorage = test === "storage-denied";
                    await page.goto("http://127.0.0.1:" + server.address().port + "/?" + test);
                    await page.waitForFunction(() => ["passed", "failed"].includes(document.title));
                    if (await page.title() !== "passed") throw Error("Database check failed");
                }
            } catch (error) {
                failed = true;
                console.error(target, engine.name(), error);
            } finally {
                await browser.close();
            }
        }
    } finally {
        server.close();
    }
}
if (failed) process.exitCode = 1;

import { chromium, firefox, webkit } from "playwright";
import { createServer } from "node:http";
import { readFile, readdir } from "node:fs/promises";
import { basename, join } from "node:path";

const serve = async target => {
    const root = "build/kotlin-webpack/" + target + "/developmentExecutable";
    const files = await readdir(root);
    const bundle = files.find(f => f === "dbflow-browser.js") ?? files.find(f => f.endsWith(".js"));
    if (!bundle) throw Error("Missing browser bundle in " + files.join(", "));
    const server = createServer(async (request, response) => {
        const {pathname} = new URL(request.url, "http://localhost");
        try {
            if (pathname === "/") {
                response.setHeader("Content-Type", "text/html");
                response.end(`<!doctype html><title>running</title><script type="module" src="/${bundle}"></script>`);
                return;
            }
            const name = basename(pathname);
            const dir = pathname.startsWith("/sqlite/") ? "node_modules/@sqlite.org/sqlite-wasm/dist"
                : name === "dbflow-worker.js" ? "." : root;
            response.setHeader("Content-Type", name.endsWith(".wasm") ? "application/wasm" : "text/javascript");
            response.end(await readFile(join(dir, name)));
        } catch {
            response.writeHead(404).end();
        }
    });
    await new Promise(resolve => server.listen(0, "127.0.0.1", resolve));
    return server;
};

for (const target of ["js", "wasmJs"]) {
    const server = await serve(target);
    try {
        for (const engine of [chromium, firefox, webkit]) {
            const browser = await engine.launch();
            try {
                const page = await browser.newPage();
                page.on("pageerror", error => console.error(error.message));
                page.on("console", message => console.log(message.text()));
                for (const test of ["memory", "persistent", "persistent-reload"]) {
                    console.log(target, engine.name(), test);
                    await page.goto("http://127.0.0.1:" + server.address().port + "/?" + test);
                    await page.waitForFunction(() => ["passed", "failed"].includes(document.title));
                    if (await page.title() !== "passed") throw Error("Database check failed");
                }
            } finally {
                await browser.close();
            }
        }
    } finally {
        server.close();
    }
}

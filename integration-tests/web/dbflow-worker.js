// AndroidX WebWorkerSQLiteDriver protocol. Each worker owns exactly one SQLite connection.
let db, sqlite, pool, releaseLock;
let nextId = 0;
const statements = new Map();

async function acquirePool() {
    if (!navigator.storage?.getDirectory || !self.FileSystemFileHandle?.prototype.createSyncAccessHandle) {
        throw Error("Persistent storage unavailable");
    }
    // OPFS exclusive sync access handles also prevent a second pool from
    // opening the same files. Use Web Locks for an early, clearer error.
    if (navigator.locks) {
        await new Promise((resolve, reject) => {
            navigator.locks.request("dbflow-opfs", { ifAvailable: true }, lock => {
                if (!lock) return reject(Error("Database in use"));
                return new Promise(release => {
                    releaseLock = release;
                    resolve();
                });
            }).catch(reject);
        });
    }
    pool = await sqlite.installOpfsSAHPoolVfs({ name: "dbflow-opfs", directory: "/dbflow" });
}

async function dispatch({cmd, fileName, databaseId, statementId, sql, bindings}) {
    if (cmd === "open") {
        if (db) throw Error("Database already open");
        sqlite ??= await (await import("/sqlite/index.mjs")).default();
        if (fileName === ":memory:") db = new sqlite.oo1.DB(":memory:", "c");
        else {
            if (!/^[a-zA-Z0-9_-]+\.db$/.test(fileName)) throw Error("Invalid database name");
            await acquirePool();
            db = new pool.OpfsSAHPoolDb("/" + fileName, "c");
        }
        return {databaseId: 1};
    }
    if (cmd === "close") {
        if (statementId != null) {
            statements.get(statementId)?.finalize();
            statements.delete(statementId);
        } else {
            statements.forEach(stmt => stmt.finalize());
            statements.clear();
            db?.close();
            db = undefined;
            releaseLock?.();
        }
        return;
    }
    if (cmd === "prepare" && databaseId === 1) {
        const stmt = db.prepare(sql);
        statements.set(++nextId, stmt);
        const columnNames = Array.from({length: stmt.columnCount}, (_, i) => stmt.getColumnName(i));
        return {statementId: nextId, parameterCount: stmt.parameterCount, columnNames};
    }
    if (cmd !== "step" || !statements.has(statementId)) throw Error("Invalid statement");
    const stmt = statements.get(statementId);
    const rows = [], columnTypes = [];
    try {
        if (bindings?.length) stmt.bind(bindings);
        while (stmt.step()) {
            const row = stmt.get([]);
            if (!rows.length) {
                for (let i = 0; i < row.length; ++i) {
                    columnTypes.push(sqlite.capi.sqlite3_column_type(stmt.pointer, i));
                }
            }
            if (row.some(v => typeof v === "bigint")) throw Error("Select large integers as TEXT");
            rows.push(row);
        }
        return {rows, columnTypes};
    } finally {
        stmt.reset(true);
    }
}

let queue = Promise.resolve();
self.onmessage = ({data: {id, data}}) => {
    queue = queue.then(async () => {
        try {
            const result = await dispatch(data);
            if (data.cmd !== "close") self.postMessage({id, data: result});
        } catch (err) {
            if (data.cmd !== "close") self.postMessage({id, error: err.message});
        }
    });
};

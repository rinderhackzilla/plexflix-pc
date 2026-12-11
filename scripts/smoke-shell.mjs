import { spawn } from "node:child_process";
import { once } from "node:events";
import { mkdtemp } from "node:fs/promises";
import { createServer } from "node:net";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";
import { setTimeout as delay } from "node:timers/promises";

const probe = createServer().listen(0, "127.0.0.1");
await once(probe, "listening");
const { port } = probe.address();
await new Promise((done) => probe.close(done));
const browserData = await mkdtemp(join(tmpdir(), "plexflix-smoke-"));
const binary = resolve("src-tauri/target/debug/plexflix.exe");
const app = spawn(binary, [], {
  windowsHide: true,
  stdio: "ignore",
  env: {
    ...process.env,
    WEBVIEW2_USER_DATA_FOLDER: browserData,
    WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS: `--remote-debugging-address=127.0.0.1 --remote-debugging-port=${port}`,
  },
});
let processError;
app.on("error", (error) => { processError = error; });

async function until(read, label, timeoutMs = 12_000) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    if (processError) throw processError;
    if (app.exitCode !== null) throw new Error(`Plexflix exited with code ${app.exitCode}`);
    const value = await read();
    if (value) return value;
    await delay(200);
  }
  throw new Error(`Timed out waiting for ${label}`);
}

let socket;
try {
  const target = await until(async () => {
    const url = `http://127.0.0.1:${port}/json/list`;
    const response = await fetch(url, { signal: AbortSignal.timeout(1000) }).catch(() => undefined);
    if (!response?.ok) return undefined;
    return (await response.json()).find((page) => page.type === "page" && page.url.includes("tauri.localhost"));
  }, "packaged WebView");

  socket = new WebSocket(target.webSocketDebuggerUrl);
  await new Promise((done, error) => {
    socket.addEventListener("open", done, { once: true });
    socket.addEventListener("error", error, { once: true });
  });
  let nextId = 0;
  async function evaluate(expression) {
    const id = ++nextId;
    return new Promise((done, error) => {
      const timer = setTimeout(() => {
        socket.removeEventListener("message", receive);
        error(new Error("WebView evaluation timed out"));
      }, 2500);
      function receive(event) {
        const reply = JSON.parse(event.data);
        if (reply.id !== id) return;
        clearTimeout(timer);
        socket.removeEventListener("message", receive);
        if (reply.error || reply.result?.exceptionDetails) error(new Error("WebView evaluation failed"));
        else done(reply.result.result.value);
      }
      socket.addEventListener("message", receive);
      socket.send(JSON.stringify({ id, method: "Runtime.evaluate", params: { expression, returnByValue: true } }));
    });
  }

  const heading = await until(() => evaluate("document.querySelector('h1')?.textContent"), "shell and initial IPC");
  if (!["Connect to Plex", "Choose a profile", "Your libraries"].includes(heading)) {
    throw new Error("Unexpected Plexflix shell state");
  }
  console.log("Packaged WebView rendered and initial Rust IPC passed.");

  const expiry = process.argv.includes("--live-expiry");
  if (process.argv.includes("--live-qr") || expiry) {
    if (heading !== "Connect to Plex") throw new Error("Live QR acceptance requires a signed-out app profile.");
    await evaluate("[...document.querySelectorAll('button')].find((item) => item.textContent === 'Scan QR code').click()");
    await until(() => evaluate("document.querySelector('.attempt img')?.src.startsWith('data:image/png')"), "a live Plex QR code");
    if (expiry) {
      console.log("Unclaimed Plex attempt started. Waiting for its real deadline.");
      const expiryStatus = "document.querySelector('[role=alert]')?.textContent?.includes('expired') && !document.querySelector('.attempt')";
      // A 15-minute wait spans many WebView evaluations; one slow evaluation in a
      // hidden window must not end the run before the real deadline is observed.
      await until(() => evaluate(expiryStatus).catch(() => undefined), "the real Plex QR deadline", 930_000);
      await evaluate("[...document.querySelectorAll('button')].find((item) => item.textContent === 'Scan QR code').click()");
      await until(() => evaluate("document.querySelector('.attempt img')?.src.startsWith('data:image/png')"), "a new QR code after expiry");
      console.log("Unclaimed live Plex QR attempt expired and a fresh attempt started.");
    }
    await evaluate("[...document.querySelectorAll('button')].find((item) => item.textContent === 'Cancel').click()");
    await until(() => evaluate("!document.querySelector('.attempt') && !document.querySelector('button:disabled')"), "sign-in cancellation");
    console.log("Live Plex QR rendered and cancellation passed.");
  }
} finally {
  socket?.close();
  app.kill();
}

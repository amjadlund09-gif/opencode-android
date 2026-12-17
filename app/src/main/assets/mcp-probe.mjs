// Minimal MCP client used by the OpenCode Android app to verify a server
// without going through OpenCode itself.
//
// Usage: node mcp-probe.mjs '<spec-json>'
//
// spec: {
//   type: "local" | "remote",
//   command: ["npx", "-y", "pkg"],
//   cwd: "/workspace",
//   env: { NAME: "value" },
//   url: "https://.../mcp",
//   headers: { "Header": "value" },
//   timeout: 30000
// }
//
// Prints exactly one line starting with MCP_PROBE_RESULT: followed by JSON:
//   { ok: true, protocolVersion, serverInfo, tools: [{ name, description }] }
//   { ok: false, error, needsAuth?: true, stderr }

import { spawn } from "node:child_process";

const spec = JSON.parse(process.argv[2] || "{}");
const TIMEOUT = Math.max(5000, Math.min(180000, Number(spec.timeout) || 30000));
const PROTOCOL_VERSION = spec.protocolVersion || "2025-06-18";

let finished = false;
let child = null;
const timers = [];
let stderrText = "";

function tail(text) {
  stderrText = (stderrText + text).slice(-4000);
}

function clearTimers() {
  for (const t of timers) {
    try { clearTimeout(t); } catch (_) {}
  }
  timers.length = 0;
}

function finish(result) {
  if (finished) return;
  finished = true;
  clearTimers();
  try { child && child.kill("SIGKILL"); } catch (_) {}
  const payload = Object.assign({}, result);
  if (!payload.ok && !payload.stderr && stderrText) payload.stderr = stderrText;
  if (payload.stderr && payload.stderr.length > 2000) payload.stderr = payload.stderr.slice(-2000);
  process.stdout.write("MCP_PROBE_RESULT:" + JSON.stringify(payload) + "\n");
  setTimeout(() => process.exit(0), 40);
}

timers.push(
  setTimeout(() => {
    finish({ ok: false, error: "Timed out after " + TIMEOUT + " ms while waiting for the MCP server" });
  }, TIMEOUT),
);

function normalizeTool(t) {
  return {
    name: typeof t.name === "string" ? t.name : String(t.name || ""),
    description: typeof t.description === "string" ? t.description : "",
  };
}

function rpcErrorMessage(msg) {
  if (!msg) return "No response from the MCP server";
  if (msg.error) {
    return String(msg.error.message || msg.error.code || "JSON-RPC error");
  }
  return "Unexpected response from the MCP server";
}

// ---------------------------------------------------------------- local stdio

function runLocal() {
  const command = spec.command || [];
  if (!command.length) return finish({ ok: false, error: "No command configured" });

  const env = Object.assign({}, process.env, spec.env || {});
  // Never inherit the app's own secrets into a third-party server beyond what
  // the user configured for it.
  for (const key of Object.keys(env)) {
    if (key.startsWith("MCP_") && !(spec.env && Object.prototype.hasOwnProperty.call(spec.env, key))) {
      delete env[key];
    }
  }
  env.CI = "1";
  env.NO_COLOR = "1";

  try {
    child = spawn(command[0], command.slice(1), {
      cwd: spec.cwd || "/workspace",
      env,
      stdio: ["pipe", "pipe", "pipe"],
    });
  } catch (e) {
    return finish({ ok: false, error: "Could not start server: " + (e && e.message ? e.message : String(e)) });
  }

  child.on("error", (e) => {
    finish({ ok: false, error: "Could not start server: " + (e && e.message ? e.message : String(e)) });
  });
  child.stderr.on("data", (d) => tail(d.toString()));
  child.stdin.on("error", () => {});

  let buffer = "";
  let initialized = false;
  let tools = [];
  let page = 0;
  let serverInfo = null;
  let protocolVersion = PROTOCOL_VERSION;

  function send(message) {
    try {
      child.stdin.write(JSON.stringify(message) + "\n");
    } catch (_) {}
  }

  function requestTools() {
    page += 1;
    send({ jsonrpc: "2.0", id: 100 + page, method: "tools/list", params: {} });
  }

  function handle(message) {
    if (message.id === 1) {
      if (message.error) return finish({ ok: false, error: rpcErrorMessage(message) });
      const result = message.result || {};
      serverInfo = result.serverInfo || null;
      protocolVersion = result.protocolVersion || PROTOCOL_VERSION;
      initialized = true;
      send({ jsonrpc: "2.0", method: "notifications/initialized", params: {} });
      requestTools();
      return;
    }
    if (message.id >= 101) {
      if (message.error) {
        // A server may connect but not implement tools at all.
        if (tools.length === 0) {
          return finish({ ok: false, error: "Server connected, but tools/list failed: " + rpcErrorMessage(message) });
        }
        return done();
      }
      const result = message.result || {};
      const list = Array.isArray(result.tools) ? result.tools : [];
      for (const t of list) tools.push(normalizeTool(t));
      if (result.nextCursor && page < 10) {
        send({ jsonrpc: "2.0", id: 100 + page + 1, method: "tools/list", params: { cursor: String(result.nextCursor) } });
        page += 1;
      } else {
        done();
      }
    }
  }

  function done() {
    finish({ ok: true, protocolVersion, serverInfo, tools });
  }

  child.stdout.on("data", (chunk) => {
    buffer += chunk.toString();
    let idx;
    while ((idx = buffer.indexOf("\n")) >= 0) {
      const line = buffer.slice(0, idx).trim();
      buffer = buffer.slice(idx + 1);
      if (!line) continue;
      let message;
      try {
        message = JSON.parse(line);
      } catch (_) {
        continue;
      }
      handle(message);
      if (finished) return;
    }
  });

  send({
    jsonrpc: "2.0",
    id: 1,
    method: "initialize",
    params: {
      protocolVersion: PROTOCOL_VERSION,
      capabilities: {},
      clientInfo: { name: "opencode-android", version: "1.1.0" },
    },
  });

  // Some servers exit immediately; surface that instead of waiting for the timer.
  child.on("exit", (code, signal) => {
    if (!initialized && !finished) {
      finish({
        ok: false,
        error:
          "Server exited before the MCP handshake completed (code " +
          code + (signal ? ", signal " + signal : "") + ")",
      });
    }
  });
}

// --------------------------------------------------------------- remote HTTP

function parseBody(text, contentType) {
  const ct = (contentType || "").toLowerCase();
  if (ct.includes("text/event-stream")) {
    const messages = [];
    for (const line of text.split(/\r?\n/)) {
      const trimmed = line.trim();
      if (!trimmed.startsWith("data:")) continue;
      const data = trimmed.slice(5).trim();
      if (!data || data === "[DONE]") continue;
      try {
        messages.push(JSON.parse(data));
      } catch (_) {}
    }
    return messages;
  }
  if (!text.trim()) return [];
  try {
    const parsed = JSON.parse(text);
    return Array.isArray(parsed) ? parsed : [parsed];
  } catch (_) {
    return [];
  }
}

async function runRemote() {
  const url = spec.url;
  if (!url) return finish({ ok: false, error: "No URL configured" });

  let sessionId = "";
  const baseHeaders = Object.assign(
    { "content-type": "application/json", accept: "application/json, text/event-stream" },
    spec.headers || {},
  );

  async function post(payload) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), TIMEOUT);
    timers.push(timer);
    const headers = Object.assign({}, baseHeaders);
    if (sessionId) headers["mcp-session-id"] = sessionId;
    let response;
    try {
      response = await fetch(url, {
        method: "POST",
        headers,
        body: JSON.stringify(payload),
        signal: controller.signal,
        redirect: "follow",
      });
    } finally {
      clearTimeout(timer);
    }

    const sid = response.headers.get("mcp-session-id");
    if (sid) sessionId = sid;

    if (response.status === 401 || response.status === 403) {
      const text = await response.text().catch(() => "");
      const error = new Error("HTTP " + response.status + " - the server requires authentication");
      error.needsAuth = true;
      error.detail = text.slice(0, 400);
      throw error;
    }
    if (!response.ok && response.status !== 202 && response.status !== 204) {
      const text = await response.text().catch(() => "");
      const error = new Error("HTTP " + response.status + " from " + url);
      error.detail = text.slice(0, 400);
      throw error;
    }
    const text = await response.text().catch(() => "");
    return parseBody(text, response.headers.get("content-type") || "");
  }

  try {
    const initMessages = await post({
      jsonrpc: "2.0",
      id: 1,
      method: "initialize",
      params: {
        protocolVersion: PROTOCOL_VERSION,
        capabilities: {},
        clientInfo: { name: "opencode-android", version: "1.1.0" },
      },
    });
    const init = initMessages.find((m) => m && m.id === 1);
    if (!init) return finish({ ok: false, error: "The server did not answer the initialize request" });
    if (init.error) return finish({ ok: false, error: rpcErrorMessage(init) });

    const result = init.result || {};
    try {
      await post({ jsonrpc: "2.0", method: "notifications/initialized", params: {} });
    } catch (_) {}

    const tools = [];
    let cursor = null;
    for (let page = 0; page < 10; page += 1) {
      const params = cursor ? { cursor } : {};
      const messages = await post({ jsonrpc: "2.0", id: 100 + page, method: "tools/list", params });
      const answer = messages.find((m) => m && m.id === 100 + page);
      if (!answer) {
        if (page === 0) return finish({ ok: false, error: "The server did not answer tools/list" });
        break;
      }
      if (answer.error) {
        if (page === 0) {
          return finish({ ok: false, error: "Server connected, but tools/list failed: " + rpcErrorMessage(answer) });
        }
        break;
      }
      const list = Array.isArray(answer.result && answer.result.tools) ? answer.result.tools : [];
      for (const t of list) tools.push(normalizeTool(t));
      const next = answer.result && answer.result.nextCursor;
      if (!next) break;
      cursor = String(next);
    }

    finish({ ok: true, protocolVersion: result.protocolVersion || PROTOCOL_VERSION, serverInfo: result.serverInfo || null, tools });
  } catch (e) {
    if (e && e.needsAuth) {
      return finish({ ok: false, needsAuth: true, error: e.message, detail: e.detail || "" });
    }
    const message = e && e.name === "AbortError" ? "Timed out while contacting " + url : String((e && e.message) || e);
    finish({ ok: false, error: message, detail: (e && e.detail) || "" });
  }
}

if (spec.type === "remote") {
  runRemote();
} else {
  runLocal();
}

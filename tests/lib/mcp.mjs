// Connects to the mod with the official MCP SDKs: v2 speaks the 2026-07-28 protocol, v1 the older handshake.
import { Client as LegacyClient } from '@modelcontextprotocol/sdk/client/index.js';
import { StdioClientTransport } from '@modelcontextprotocol/sdk/client/stdio.js';
import { StreamableHTTPClientTransport as LegacyTransport } from '@modelcontextprotocol/sdk/client/streamableHttp.js';
import { Client, StreamableHTTPClientTransport } from '@modelcontextprotocol/client';
import { existsSync } from 'node:fs';
import { readFile } from 'node:fs/promises';
import path from 'node:path';

const sleep = ms => new Promise(r => setTimeout(r, ms));

export async function readToken(instance, timeoutMs = 60000) {
  const file = path.join(instance.dir, 'config', 'endermcp', 'token.txt');
  for (const end = Date.now() + timeoutMs; Date.now() < end; await sleep(200))
    if (existsSync(file)) return (await readFile(file, 'utf8')).trim();
  throw new Error('No token file at ' + file);
}

/** Wraps an SDK client: call() returns parsed JSON or throws the tool's error text. */
class Session {
  constructor(client, era) { this.client = client; this.era = era; }

  async raw(name, args = {}) {
    return this.client.callTool({ name, arguments: args }, ...(this.era === 'legacy' ? [undefined, { timeout: 120000 }] : [{ timeout: 120000 }]));
  }

  async call(name, args = {}) {
    const r = await this.raw(name, args);
    const text = r.content.find(c => c.type === 'text')?.text ?? '';
    if (r.isError) throw Object.assign(new Error(text), { tool: name, toolError: true });
    try { return JSON.parse(text); } catch { return text; }
  }

  /** Expects a tool error and returns its text. */
  async fails(name, args = {}) {
    try {
      const r = await this.call(name, args);
      throw new Error(`${name} should have failed but returned ${JSON.stringify(r).slice(0, 400)}`);
    } catch (e) {
      if (e.toolError) return e.message;
      throw e;
    }
  }

  /** Starts a task tool and waits for its end. Returns the final task object. */
  async task(name, args = {}, timeoutMs = 90000) {
    let t = await this.call(name, args);
    for (const end = Date.now() + timeoutMs; t.status === 'running'; ) {
      if (Date.now() > end) throw new Error(`${name} still running: ${JSON.stringify(t)}`);
      t = await this.call('task_status', { task_id: t.task_id, wait_seconds: 10 });
    }
    return t;
  }

  close() { return this.client.close(); }
}

/** The way the README connects Claude Desktop: a program that Claude Desktop starts passes everything on. */
export async function connectThroughBridge(token, port) {
  const bridge = path.join(import.meta.dirname, '..', 'node_modules', 'mcp-remote', 'dist', 'proxy.js');
  const client = new LegacyClient({ name: 'bridge test', version: '1.0.0' });
  await client.connect(new StdioClientTransport({
    command: process.execPath, stderr: 'ignore',
    args: [bridge, `http://127.0.0.1:${port}/mcp`, '--transport', 'http-only', '--no-oauth', '--header', 'Authorization:${AUTH_HEADER}'],
    env: { ...process.env, AUTH_HEADER: `Bearer ${token}` },
  }));
  return new Session(client, 'legacy');
}

export async function connect(token, { era = 'modern', port = 25599, name = 'EnderMCP tests' } = {}) {
  const url = new URL(`http://127.0.0.1:${port}/mcp`);
  const options = { requestInit: { headers: { Authorization: `Bearer ${token}` } } };
  const info = { name, version: '1.0.0' };
  const client = era === 'legacy' ? new LegacyClient(info) : new Client(info, { versionNegotiation: { mode: { pin: '2026-07-28' } } });
  await client.connect(era === 'legacy' ? new LegacyTransport(url, options) : new StreamableHTTPClientTransport(url, options));
  return new Session(client, era);
}

/** Waits until a world is loaded and the player can act. */
export async function waitForWorld(session, timeoutMs = 60000) {
  let last;
  for (const end = Date.now() + timeoutMs; Date.now() < end; await sleep(250)) {
    try {
      last = await session.call('get_status');
      if (last.position && last.ai_control === 'on' && !last.open_screen) return last;
    } catch (e) { last = e.message; }
  }
  throw new Error('World not ready: ' + JSON.stringify(last));
}

export { sleep };

/** Repeats a check until it returns something truthy, and returns that. */
export async function until(check, { timeoutMs = 10000, everyMs = 100, what = check.toString() } = {}) {
  for (const end = Date.now() + timeoutMs; ; await sleep(everyMs)) {
    const r = await check();
    if (r) return r;
    if (Date.now() > end) throw new Error('Never became true: ' + what);
  }
}

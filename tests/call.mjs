// Calls one tool of a running game: node call.mjs <instance name> <port> <tool> ['{"json": "arguments"}'] [image file]
// Instead of a tool: about (what an AI is told at the start), list (all tools), describe '{"tool": "name"}' (one with its arguments)
import { WORK } from './lib/versions.mjs';
import { writeFile } from 'node:fs/promises';
import path from 'node:path';
import { connect, readToken } from './lib/mcp.mjs';

const [name, port, tool, args = '{}', file = 'results/call.jpg'] = process.argv.slice(2);
const s = await connect(await readToken({ dir: path.join(WORK, 'instances', name) }), { port });
const text = lines => ({ content: lines.map(l => ({ type: 'text', text: l })) });
const tools = async () => (await s.client.listTools()).tools;
const r = tool === 'about' ? text([s.client.getInstructions()])
  : tool === 'list' ? text((await tools()).map(t => `${t.name}: ${t.description}`))
  : tool === 'describe' ? text((await tools()).filter(t => t.name === JSON.parse(args).tool).map(t => JSON.stringify({ name: t.name, description: t.description, input: t.inputSchema }, null, 1)))
  : await s.raw(tool, JSON.parse(args));
for (const c of r.content) {
  if (c.type === 'text') console.log((r.isError ? 'ERROR ' : '') + c.text);
  else await writeFile(file, Buffer.from(c.data, 'base64')).then(() => console.log(file));
}
await s.close();

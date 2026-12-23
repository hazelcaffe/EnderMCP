// Calls one tool of a running game: node call.mjs <instance name> <port> <tool> ['{"json": "arguments"}'] [image file]
import { WORK } from './lib/versions.mjs';
import { writeFile } from 'node:fs/promises';
import path from 'node:path';
import { connect, readToken } from './lib/mcp.mjs';

const [name, port, tool, args = '{}', file = 'results/call.jpg'] = process.argv.slice(2);
const s = await connect(await readToken({ dir: path.join(WORK, 'instances', name) }), { port });
const r = tool === 'list' ? { content: (await s.client.listTools()).tools.map(t => ({ type: 'text', text: t.name })) } : await s.raw(tool, JSON.parse(args));
for (const c of r.content) {
  if (c.type === 'text') console.log((r.isError ? 'ERROR ' : '') + c.text);
  else await writeFile(file, Buffer.from(c.data, 'base64')).then(() => console.log(file));
}
await s.close();

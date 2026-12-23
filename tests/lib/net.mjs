import { createHash } from 'node:crypto';
import { existsSync } from 'node:fs';
import { mkdir, readFile, rename, writeFile } from 'node:fs/promises';
import path from 'node:path';

const hash = (algo, data) => createHash(algo).update(data).digest('hex');

export async function json(url) {
  const r = await fetch(url);
  if (!r.ok) throw new Error(`${r.status} for ${url}`);
  return r.json();
}

/** Downloads to a file once, checking the hash if one is known. */
export async function download(url, file, { sha1, sha512 } = {}) {
  if (existsSync(file)) {
    if (!sha1 && !sha512) return file;
    const data = await readFile(file);
    if ((!sha1 || hash('sha1', data) === sha1) && (!sha512 || hash('sha512', data) === sha512)) return file;
  }
  for (let attempt = 1; ; attempt++) {
    try {
      const r = await fetch(url);
      if (!r.ok) throw new Error(`${r.status} for ${url}`);
      const data = Buffer.from(await r.arrayBuffer());
      if (sha1 && hash('sha1', data) !== sha1) throw new Error(`Wrong hash for ${url}`);
      if (sha512 && hash('sha512', data) !== sha512) throw new Error(`Wrong hash for ${url}`);
      await mkdir(path.dirname(file), { recursive: true });
      await writeFile(file + '.part', data);
      await rename(file + '.part', file);
      return file;
    } catch (e) {
      if (attempt >= 4) throw e;
      await new Promise(res => setTimeout(res, 400 * attempt));
    }
  }
}

export async function pool(items, size, work) {
  const queue = [...items];
  await Promise.all(Array.from({ length: size }, async () => {
    while (queue.length) await work(queue.shift());
  }));
}

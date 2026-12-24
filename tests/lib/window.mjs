import { execFile } from 'node:child_process';
import { existsSync } from 'node:fs';
import { rename, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const script = path.join(path.dirname(fileURLToPath(import.meta.url)), 'window.ps1');

function run(pid, action, a = 0, b = 0) {
  return new Promise((resolve, reject) => execFile('powershell', ['-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', script, String(pid), action, String(a), String(b)],
    (error, out, err) => error ? reject(new Error(err || error.message)) : resolve(JSON.parse(out.trim().split(/\r?\n/).pop()))));
}

const KEYS = { end: [0x23, 0x14F], home: [0x24, 0x147], escape: [0x1B, 0x01], enter: [0x0D, 0x1C], space: [0x20, 0x39], e: [0x45, 0x12], t: [0x54, 0x14], rightShift: [0x10, 0x36], f2: [0x71, 0x3C] };

/** Since 26.3: process ID to the file that tests/agent/SdlInput.java reads. */
export const sdlInput = new Map();
// SDL's scancode and keycode
const SDL_KEYS = { end: [77, 0x4000004D], home: [74, 0x4000004A], escape: [41, 0x1B], enter: [40, 0x0D], space: [44, 0x20], e: [8, 0x65], t: [23, 0x74], rightShift: [229, 0x400000E5], f2: [59, 0x4000003B] };
let pointer = [0, 0];

async function sdl(file, ...lines) {
  await writeFile(file + '.new', lines.join('\n'));
  await rename(file + '.new', file);
  for (let i = 0; existsSync(file); i++) {
    if (i > 200) throw new Error('The game did not take the test input');
    await new Promise(r => setTimeout(r, 25));
  }
}

const sdlPlayer = file => {
  const move = (x, y) => 'move ' + (pointer = [Math.round(x), Math.round(y)]).join(' ');
  const button = () => ['button ' + pointer.join(' ') + ' 1', 'wait 40', 'button ' + pointer.join(' ') + ' 0'];
  return {
    press: key => sdl(file, `key ${SDL_KEYS[key].join(' ')} 1`, 'wait 40', `key ${SDL_KEYS[key].join(' ')} 0`),
    click: (x, y) => sdl(file, move(x, y), 'wait 40', ...button()),
    move: (x, y) => sdl(file, move(x, y)),
    clickWithoutMoving: () => sdl(file, ...button()),
  };
};

/** Acts as the person at the keyboard, on a game window that these tests opened. */
export const player = pid => ({
  press: key => run(pid, 'key', ...KEYS[key]),
  click: (x, y) => run(pid, 'click', Math.round(x), Math.round(y)),
  move: (x, y) => run(pid, 'move', Math.round(x), Math.round(y)),
  clickWithoutMoving: () => run(pid, 'button'),
  aside: () => run(pid, 'aside'),
  resize: (w, h) => run(pid, 'resize', w, h),
  info: () => run(pid, 'info'),
  close: () => run(pid, 'close'),
  ...(sdlInput.has(pid) ? sdlPlayer(sdlInput.get(pid)) : {}),
});

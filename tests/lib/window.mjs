import { execFile } from 'node:child_process';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const script = path.join(path.dirname(fileURLToPath(import.meta.url)), 'window.ps1');

function run(pid, action, a = 0, b = 0) {
  return new Promise((resolve, reject) => execFile('powershell', ['-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', script, String(pid), action, String(a), String(b)],
    (error, out, err) => error ? reject(new Error(err || error.message)) : resolve(JSON.parse(out.trim().split(/\r?\n/).pop()))));
}

const KEYS = { end: [0x23, 0x14F], home: [0x24, 0x147], escape: [0x1B, 0x01], enter: [0x0D, 0x1C], space: [0x20, 0x39], e: [0x45, 0x12], t: [0x54, 0x14], rightShift: [0x10, 0x36], f2: [0x71, 0x3C] };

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
});

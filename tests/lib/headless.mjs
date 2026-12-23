// Starts this very script again on a desktop that nobody sees, so that a person can go on working while games are tested.
// ENDERMCP_SHOW=1 shows the games instead.
import { spawnSync } from 'node:child_process';
import path from 'node:path';

if (process.platform === 'win32' && !process.env.ENDERMCP_SHOW && !process.env.ENDERMCP_HEADLESS) {
  const quote = a => '"' + a.replace(/(\\*)"/g, '$1$1\\"').replace(/(\\+)$/, '$1$1') + '"';
  const line = [process.execPath, ...process.execArgv, ...process.argv.slice(1)].map(quote).join(' ');
  const r = spawnSync('powershell', ['-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', path.join(import.meta.dirname, 'headless.ps1'), String(process.pid)],
    { stdio: 'inherit', env: { ...process.env, ENDERMCP_HEADLESS: line } });
  process.exit(r.status ?? 1);
}

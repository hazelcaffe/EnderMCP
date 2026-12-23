// The light/dark switch. It runs before the page is drawn, so a saved choice doesn't flash the other colours first.
{
  const root = document.documentElement, system = matchMedia('(prefers-color-scheme: dark)');
  const read = () => { try { return localStorage.getItem('theme'); } catch { return null; } };
  const isDark = () => (root.dataset.theme ?? (system.matches ? 'dark' : 'light')) === 'dark';
  const saved = read();
  if (saved === 'dark' || saved === 'light') root.dataset.theme = saved;
  document.addEventListener('DOMContentLoaded', () => {
    const button = document.querySelector('.theme');
    const label = () => { button.textContent = isDark() ? 'Light mode' : 'Dark mode'; };
    button.addEventListener('click', () => {
      root.dataset.theme = isDark() ? 'light' : 'dark';
      try { localStorage.setItem('theme', root.dataset.theme); } catch { /* private windows: the choice lasts for this page */ }
      label();
    });
    system.addEventListener('change', label);
    button.hidden = false;
    label();
  });
}

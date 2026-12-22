import { Moon, Sun, Store } from 'lucide-react';
import { useState } from 'react';
export function Brand() {
  return (
    <a href="/" className="brand">
      <Store aria-hidden />
      Dukaan<span>Saathi</span>
    </a>
  );
}
export function Theme() {
  const [dark, set] = useState(document.documentElement.dataset.theme === 'dark');
  return (
    <button
      aria-label="Dark mode"
      aria-pressed={dark}
      className="theme"
      onClick={() => {
        document.documentElement.dataset.theme = dark ? 'light' : 'dark';
        localStorage.setItem('theme', document.documentElement.dataset.theme);
        set(!dark);
      }}
    >
      {dark ? <Sun /> : <Moon />}
    </button>
  );
}

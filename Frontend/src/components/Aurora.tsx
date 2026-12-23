import { useEffect, useRef, useState } from "react";
import {
  Moon,
  Sun,
  AudioLines,
  Store,
  ShoppingBasket,
  Boxes,
  BookOpen,
  Wallet,
} from "lucide-react";

export function ThemeSwitcher() {
  const [dark, setDark] = useState(
    () => document.documentElement.dataset.theme === "dark",
  );
  useEffect(() => {
    const sync = () =>
      setDark(document.documentElement.dataset.theme === "dark");
    window.addEventListener("aurora-theme", sync);
    return () => window.removeEventListener("aurora-theme", sync);
  }, []);
  return (
    <button
      type="button"
      className="theme-switch"
      aria-label="Dark theme"
      aria-pressed={dark}
      onClick={() => {
        const next = dark ? "light" : "dark";
        document.documentElement.dataset.theme = next;
        localStorage.setItem("aurora-theme", next);
        window.dispatchEvent(new Event("aurora-theme"));
      }}
    >
      {dark ? <Sun size={18} /> : <Moon size={18} />}
    </button>
  );
}
export function Brand() {
  return (
    <span className="aurora-brand">
      <span>
        <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinejoin="round"><path d="M2 8l3-5h14l3 5H2Zm2 0v11h4v3l5-3h7V8M8 12v3m4-5v7m4-5v3"/></svg>
      </span>
      DukaanSaathi
    </span>
  );
}
export function Scene3D({
  orb = false,
  state = "",
  energy,
  workflow,
  playbackLevel,
}: {
  orb?: boolean;
  state?: string;
  workflow?: number;
  playbackLevel?: () => number;
  energy?: { current: number };
}) {
  const canvas = useRef<HTMLCanvasElement>(null),
    live = useRef(state);
  live.current = state;
  const [activate, setActivate] = useState(
    () => Boolean(energy) || !matchMedia("(max-width: 600px)").matches,
  );
  const [ready, setReady] = useState(false);
  useEffect(() => {
    setReady(false);
    if (!activate) return;
    const el = canvas.current!;
    let disposed = false,
      cleanup: (() => void) | undefined;
    const lost = (e: Event) => {
      e.preventDefault();
      cleanup?.();
      cleanup = undefined;
      setReady(false);
    };
    el.addEventListener("webglcontextlost", lost);
    const observer = new IntersectionObserver(([entry]) => {
      if (!entry.isIntersecting) return;
      observer.disconnect();
      import("./renderScene")
        .then(({ mountScene }) => {
          if (disposed) return;
          cleanup = mountScene(
            el,
            orb,
            () =>
              live.current === "SPEAKING"
                ? (playbackLevel?.() ?? 0)
                : live.current === "LISTENING"
                  ? (energy?.current ?? 0)
                  : 0,
            () => live.current,
            workflow,
          );
          setReady(true);
        })
        .catch(() => setReady(false));
    });
    observer.observe(el);
    return () => {
      disposed = true;
      observer.disconnect();
      el.removeEventListener("webglcontextlost", lost);
      cleanup?.();
    };
  }, [orb, energy, activate, workflow, playbackLevel]);
  const Illustration = [ShoppingBasket, Boxes, BookOpen, Wallet][
    workflow ?? -1
  ];
  return (
    <div className={"scene-stage " + (orb ? "orb-stage" : "shop-stage")}>
      {!ready &&
        (orb ? (
          <AudioLines aria-hidden="true" />
        ) : Illustration ? (
          <Illustration className="workflow-icon" aria-hidden="true" />
        ) : (
          <img src="/kirana.webp" alt="Miniature Indian kirana store" />
        ))}
      {!activate && (
        <button
          type="button"
          className="activate-scene"
          onClick={() => setActivate(true)}
        >
          {orb ? "Activate orb" : "Rotate in 3D"}
        </button>
      )}
      <canvas
        ref={canvas}
        style={{ opacity: ready ? 1 : 0 }}
        tabIndex={orb || !ready ? -1 : 0}
        role="img"
        aria-label={
          orb
            ? "Saathi voice visualization"
            : "Interactive kirana storefront. Use the left and right arrow keys to rotate."
        }
      />
    </div>
  );
}

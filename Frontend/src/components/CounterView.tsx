import { useRef, useEffect } from "react";
export default function CounterView({ model }: { model: string }) {
  const ref = useRef<HTMLCanvasElement>(null);
  useEffect(() => {
    const canvas = ref.current!;
    if (matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    let closed = false,
      cleanup = () => {};
    const observer = new IntersectionObserver(([entry]) => {
      if (!entry.isIntersecting) return;
      observer.disconnect();
      import("../pages/studioView")
        .then(({ mount }) => {
          if (!closed) cleanup = mount(canvas, model);
        })
        .catch(() => {});
    });
    observer.observe(canvas);
    return () => {
      closed = true;
      observer.disconnect();
      cleanup();
    };
  }, [model]);
  const poster: Record<string, string> = {
    "dukaansaathi-store": "/studio.webp",
    "payment-phone": "/terminal.webp",
    "saathi-microphone": "/market-basket.webp",
    "market-basket": "/market-basket.webp",
  };
  return (
    <div className="model-frame">
      <img
        alt=""
        loading="lazy"
        src={poster[model] || "/metrics/" + model + ".webp"}
      />
      <canvas
        key={model}
        ref={ref}
        className="counter-model"
        aria-hidden="true"
      />
    </div>
  );
}

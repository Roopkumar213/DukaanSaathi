import { useState } from "react";
import { fmt, type Sale } from "../store";
export default function RevenueTrend({ sales }: { sales: Sale[] }) {
  const [days, setDays] = useState(7),
    [selected, setSelected] = useState<number | null>(null);
  const bars = Array.from({ length: days }, (_, i) => {
    const date = new Date();
    date.setDate(date.getDate() - days + 1 + i);
    return { date, total: 0 };
  });
  const lookup = new Map(bars.map((b) => [b.date.toDateString(), b]));
  for (const s of sales) {
    const b = lookup.get(new Date(s.date).toDateString());
    if (b) b.total += s.total;
  }
  const max = Math.max(1, ...bars.map((b) => b.total));
  const points = bars.map((b, i) => [
    (i * 600) / (days - 1),
    95 - (b.total / max) * 85,
  ]);
  const line = points
    .map(([x, y], i) => (i ? "L" : "M") + x + " " + y)
    .join(" ");
  const active = bars[selected ?? days - 1];
  return (
    <section className="trend">
      <header>
        <h2>Sales trend</h2>
        <select
          aria-label="Sales trend period"
          value={days}
          onChange={(e) => {
            setDays(+e.target.value);
            setSelected(null);
          }}
        >
          <option value={7}>Last 7 days</option>
          <option value={30}>Last 30 days</option>
        </select>
      </header>
      <strong>{fmt(active.total)}</strong>
      <span>
        {active.date.toLocaleDateString(undefined, {
          month: "short",
          day: "numeric",
        })}
      </span>
      <svg
        viewBox="0 0 600 100"
        preserveAspectRatio="none"
        role="img"
        onPointerMove={e=>{
          const box=e.currentTarget.getBoundingClientRect();
          setSelected(Math.max(0,Math.min(days-1,Math.round((e.clientX-box.left)*(days-1)/box.width))));
        }}
        aria-label="Daily sales totals"
      >
        <path d="M0 5 V95 H600" stroke="currentColor" opacity=".45" fill="none"/>
        <path
          d={line + " L600 100 L0 100 Z"}
          fill="currentColor"
          opacity=".12"
        />
        <path
          d={line}
          fill="none"
          stroke="currentColor"
          strokeWidth="2"
          vectorEffect="non-scaling-stroke"
        />
        <circle cx={points[selected ?? days-1][0]} cy={points[selected ?? days-1][1]} r="4" fill="currentColor"/>
      </svg>
      <div className="flex justify-between text-xs"><span>{bars[0].date.toLocaleDateString()}</span><span>Peak {fmt(Math.max(...bars.map(b=>b.total)))}</span><span>Today</span></div>
      <input
        type="range"
        aria-label="Inspect day"
        aria-valuetext={
          active.date.toLocaleDateString() + ", " + fmt(active.total)
        }
        min={0}
        max={days - 1}
        value={selected ?? days - 1}
        onChange={(e) => setSelected(+e.target.value)}
      />
    </section>
  );
}

import { useEffect, useState } from "react";
import { paymentsApi, type PaymentDto } from "../api/paymentsApi";
import { fmt } from "../store";
export function CollectionChart({ payments }: { payments: PaymentDto[] }) {
  const [mode, setMode] = useState("All");
  const totals = new Map<string, number>();
  for (const p of payments) {
    const key = p.paymentMode.toUpperCase();
    totals.set(key, (totals.get(key) ?? 0) + p.amount);
  }
  const total = [...totals.values()].reduce((a, b) => a + b, 0);
  return (
    <section className="collection-chart">
      <h3>Collections by payment method</h3>
      {total > 0 ? (
        <>
          <label>
            Payment method{" "}
            <select value={mode} onChange={(e) => setMode(e.target.value)}>
              <option>All</option>
              {[...totals.keys()].map((m) => (
                <option key={m}>{m}</option>
              ))}
            </select>
          </label>
          {[...totals.entries()]
            .filter(([m]) => mode === "All" || mode === m)
            .map(([m, amount]) => (
              <div key={m}>
                <span>{m}</span>
                <strong>{fmt(amount)}</strong>
                <progress
                  aria-label={m + " share of collections"}
                  value={amount}
                  max={total}
                />
              </div>
            ))}
        </>
      ) : (
        <p>No collections recorded.</p>
      )}
    </section>
  );
}
export function DailyCollections() {
  const [rows, setRows] = useState<PaymentDto[] | null>(null),
    [failed, setFailed] = useState(false);
  useEffect(() => {
    let active = true;
    paymentsApi
      .getPayments()
      .then((list) => {
        if (active)
          setRows(
            list.filter(
              (p) =>
                new Date(p.createdAt).toDateString() ===
                new Date().toDateString(),
            ),
          );
      })
      .catch(() => {
        if (active) setFailed(true);
      });
    return () => {
      active = false;
    };
  }, []);
  return (
    <div className="daily-collections">
      {["CASH", "UPI"].map((mode) => (
        <article key={mode}>
          <span>{mode === "CASH" ? "Cash" : "UPI"} payments today</span>
          <strong>
            {failed
              ? "Unavailable"
              : rows
                ? fmt(
                    rows
                      .filter((p) => p.paymentMode.toUpperCase() === mode)
                      .reduce((sum, p) => sum + p.amount, 0),
                  )
                : "Loading…"}
          </strong>
        </article>
      ))}
    </div>
  );
}

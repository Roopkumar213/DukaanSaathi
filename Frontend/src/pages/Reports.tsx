import { DecisionLauncher } from '../components/ShopDecisions';
import { useState } from "react";
import { useApp, fmt } from "../store";
import RevenueTrend from "../components/RevenueTrend";
import { DailyCollections } from "../components/CollectionChart";
export default function Reports() {
  const { sales } = useApp();
  const [days, setDays] = useState(7);
  const start = new Date();
  start.setHours(0, 0, 0, 0);
  start.setDate(start.getDate() - days + 1);
  const rows = sales.filter(
    (s) =>
      new Date(s.date) >= start && new Date(s.date).getTime() <= Date.now(),
  );
  return (
    <section className="reports">
      <h1>Sales and collections</h1>
      <DecisionLauncher type="closing" />
      <div className="report-total">
        <label>
          Recorded sales{" "}
          <select value={days} onChange={(e) => setDays(+e.target.value)}>
            {[1, 7, 30, 90].map((n) => (
              <option key={n} value={n}>
                {n === 1 ? "Today" : "Last " + n + " days"}
              </option>
            ))}
          </select>
        </label>
        <h2>{fmt(rows.reduce((a, s) => a + s.total, 0))}</h2>
        <p>{rows.length} transactions in loaded sales</p>
      </div>
      <div className="report-insights">
        <RevenueTrend sales={sales} />
        <DailyCollections />
      </div>
    </section>
  );
}

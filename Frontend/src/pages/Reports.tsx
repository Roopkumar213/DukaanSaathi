import { useState } from 'react';
import { fmt, useApp } from '../store';
function Chart({
  title,
  rows,
  money = true,
}: {
  title: string;
  rows: [string, number][];
  money?: boolean;
}) {
  const max = Math.max(1, ...rows.map((r) => r[1]));
  return (
    <figure className="panel">
      <figcaption>{title}</figcaption>
      {rows.length === 0 && <p>No entries for this selection.</p>}
      {rows.map(([name, n], i) => (
        <div className="bar" key={name + i} title={name + ' · ' + (money ? fmt(n) : n)}>
          <span>{name}</span>
          <strong>{money ? fmt(n) : n}</strong>
          <i style={{ width: (100 * n) / max + '%' }} />
        </div>
      ))}
    </figure>
  );
}
export default function Reports({ compact = false }: { compact?: boolean }) {
  const { products, customers, sales, loadingData, dataError, navigate } = useApp();
  const [days, set] = useState(7);
  if (dataError) return <p role="status">Reports unavailable until shop data refreshes.</p>;
  if (loadingData) return <progress aria-label="Loading reports" />;
  const dates = Array.from({ length: days }, (_, i) => {
    const d = new Date();
    d.setDate(d.getDate() + i - days + 1);
    return d;
  });
  const totals = new Map(dates.map((d) => [d.toDateString(), 0]));
  const modes = new Map<string, number>(),
    items = new Map<string, number>();
  let count = 0;
  for (const sale of sales) {
    const day = sale.date.toDateString();
    if (!totals.has(day)) continue;
    count++;
    totals.set(day, totals.get(day)! + sale.total);
    if (sale.received > 0)
      modes.set(
        sale.paymentMode.toUpperCase(),
        (modes.get(sale.paymentMode.toUpperCase()) || 0) + sale.received,
      );
    for (const item of sale.items) items.set(item.product, (items.get(item.product) || 0) + item.total);
  }
  return (
    <section className={compact ? '' : 'p-6 max-w-[1200px] mx-auto'}>
      <div className="reporthead">
        <h2>{compact ? 'Sales overview' : 'Reports'}</h2>
        {compact ? (
          <button onClick={() => navigate('reports')}>All reports →</button>
        ) : (
          <select aria-label="Reporting period" value={days} onChange={(e) => set(+e.target.value)}>
            {[7, 14, 30].map((n) => (
              <option key={n} value={n}>
                Last {n} days
              </option>
            ))}
          </select>
        )}
      </div>
      <div className="charts">
        <Chart
          title={'Sales · ' + days + ' days'}
          rows={
            count
              ? dates.map((d) => [
                  d.toLocaleDateString(undefined, { day: 'numeric', month: 'short' }),
                  totals.get(d.toDateString())!,
                ])
              : []
          }
        />
        <Chart title="Received at checkout" rows={[...modes]} />
        {!compact && (
          <>
            <Chart
              title="Top products by sales"
              rows={[...items].sort((a, b) => b[1] - a[1]).slice(0, 10)}
            />
            <Chart
              title="Outstanding now"
              rows={customers.filter((c) => c.balance > 0).map((c) => [c.name, c.balance])}
            />
            <Chart
              title="Inventory now"
              money={false}
              rows={[
                ['Products', products.length],
                ['Low stock', products.filter((p) => p.quantity > 0 && p.quantity <= p.minStock).length],
                ['Out of stock', products.filter((p) => p.quantity <= 0).length],
              ]}
            />
            <figure className="panel">
              <figcaption>Current stock at selling price</figcaption>
              <h2>{fmt(products.reduce((sum, p) => sum + p.price * p.quantity, 0))}</h2>
            </figure>
          </>
        )}
      </div>
    </section>
  );
}

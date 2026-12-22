import { useState } from 'react';
import { fmt, useApp } from '../store';
import { Input, Button } from './ui';
export default function Checkout({ onBack }: { onBack: () => void }) {
  const { products, customers, addSale, navigate } = useApp();
  const [cart, set] = useState<Record<string, string>>({});
  const [q, search] = useState(''),
    [customer, choose] = useState(''),
    [amount, pay] = useState(''),
    [mode, method] = useState<'cash' | 'upi' | 'card'>('cash'),
    [busy, save] = useState(false);
  const [category, filter] = useState('');
  const matches = products.filter(
    (p) =>
      (!category || p.category === category) &&
      (p.name.toLowerCase().includes(q.toLowerCase()) || p.id === q),
  );
  const [extras, append] = useState<
    { id: string; name: string; unit: string; price: number; quantity?: number }[]
  >([]);
  const lines = [...products, ...extras].filter((p) => p.id in cart);
  const items = lines.map((p) => ({
    productId: p.id.startsWith('custom-') ? undefined : p.id,
    product: p.name,
    unit: p.unit,
    price: p.price,
    quantity: +cart[p.id],
    total: p.price * +cart[p.id],
  }));
  const total = +items.reduce((s, i) => s + i.total, 0).toFixed(2);
  const received = Number(amount);
  const valid =
    customer.trim() &&
    total > 0 &&
    amount.trim() !== '' &&
    Number.isFinite(received) &&
    received >= 0 &&
    received <= total &&
    lines.length === Object.keys(cart).length &&
    items.every((i, j) => i.quantity > 0 && i.quantity <= (lines[j].quantity ?? Infinity));
  function add(id: string) {
    set({ ...cart, [id]: String(Number(cart[id] || 0) + 1) });
    search('');
  }
  async function submit() {
    if (!valid || busy) return;
    save(true);
    try {
      const result = await addSale({
        customer: customer.trim(),
        items,
        total,
        received,
        paymentMode: mode,
        outstanding: total - received,
        status: received === total ? 'paid' : received ? 'partial' : 'credit',
      });
      navigate('sale-detail', { selectedSaleId: result.id });
    } catch {
      save(false);
    }
  }
  return (
    <section className="pos p-5">
      <div>
        <button onClick={onBack}>← Sales history</button>
        <h1>New bill</h1>
        <Input
          label="Search products or scan product ID"
          value={q}
          onChange={(e) => search(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === 'Enter' && matches.length === 1 && matches[0].quantity > 0) add(matches[0].id);
          }}
        />
        <select aria-label="Product category" value={category} onChange={(e) => filter(e.target.value)}>
          <option value="">All categories</option>
          {[...new Set(products.map((p) => p.category))].map((c) => (
            <option key={c}>{c}</option>
          ))}
        </select>
        <details className="mb-4">
          <summary className="text-sm font-semibold">Manual item outside catalogue</summary>
          <form
            className="panel grid gap-3"
            onSubmit={(e) => {
              e.preventDefault();
              const data = new FormData(e.currentTarget);
              const name = String(data.get('name')).trim();
              const unit = String(data.get('unit')).trim();
              const price = Number(data.get('price'));
              if (!name || !unit || price <= 0) return;
              const existing = products.find((p) => p.name.toLowerCase() === name.toLowerCase());
              if (existing) {
                search(existing.name);
                filter('');
                return;
              }
              const id = 'custom-' + extras.length;
              append([...extras, { id, name, unit, price }]);
              add(id);
              e.currentTarget.reset();
            }}
          >
            <p className="text-sm">
              For a listed item, select its catalogue entry below. Unlisted items do not change stock.
            </p>
            <Input label="Unlisted product" name="name" pattern=".*\S.*" required />
            <Input label="Unit" name="unit" pattern=".*\S.*" required />
            <Input label="Price per unit" name="price" type="number" step=".01" min=".01" required />
            <Button disabled={busy}>Add manual item</Button>
          </form>
        </details>
        <div className="catalog">
          {matches.map((p) => (
            <button
              className="panel"
              key={p.id}
              disabled={busy || p.quantity <= 0}
              onClick={() => add(p.id)}
            >
              <b>{p.name}</b>
              <br />
              {fmt(p.price)} / {p.unit}
              <br />
              <small>{p.quantity} in stock</small>
            </button>
          ))}
        </div>
        {!matches.length && <p>No matching products.</p>}
      </div>
      <fieldset className="panel" disabled={busy}>
        <h2>Cart · {lines.length}</h2>
        {lines.map((p, i) => (
          <div key={p.id} className="line">
            <Input
              type="number"
              step="any"
              min={0}
              max={p.quantity}
              label={p.name + ' · ' + fmt(p.price) + '/' + p.unit}
              value={cart[p.id]}
              onChange={(e) => set({ ...cart, [p.id]: e.target.value })}
              error={
                p.quantity !== undefined && items[i].quantity > p.quantity
                  ? 'Only ' + p.quantity + ' available'
                  : undefined
              }
            />
            <b>{fmt(items[i].total)}</b>
            <button
              aria-label={'Remove ' + p.name}
              onClick={() => {
                const next = { ...cart };
                delete next[p.id];
                set(next);
              }}
            >
              ×
            </button>
          </div>
        ))}
        <Input
          label="Customer name"
          list="clients"
          value={customer}
          onChange={(e) => choose(e.target.value)}
        />
        <datalist id="clients">
          {customers.map((c) => (
            <option key={c.id} value={c.name} />
          ))}
        </datalist>
        <select
          aria-label="Payment method"
          value={mode}
          onChange={(e) => method(e.target.value as typeof mode)}
        >
          <option value="cash">Cash</option>
          <option value="upi">UPI · manual</option>
          <option value="card">Card</option>
        </select>
        <Input
          type="number"
          label="Amount received (0 for full credit)"
          required
          min={0}
          max={total}
          step="0.01"
          value={amount}
          onChange={(e) => pay(e.target.value)}
          error={received > total || received < 0 ? 'Check amount' : undefined}
        />
        <button type="button" onClick={() => pay(String(total))} disabled={!total}>Paid in full</button>
        <p>Balance due {amount.trim() ? fmt(Math.max(0, total - received)) : '—'}</p>
        <Button className="w-full" loading={busy} disabled={!valid} onClick={submit}>
          Confirm sale · {fmt(total)}
        </Button>
      </fieldset>
    </section>
  );
}

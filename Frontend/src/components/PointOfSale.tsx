import { useRef, useState } from "react";
import { ShoppingBasket, PackagePlus, Trash2 } from "lucide-react";
import { fmt, useApp, type Product, type SaleItem } from "../store";
import { Button, Input, Modal } from "./ui";
export default function PointOfSale({ onBack }: { onBack: () => void }) {
  const { products, customers, addSale, navigate } = useApp();
  const [search, setSearch] = useState(""),
    [customer, setCustomer] = useState(""),
    [received, setReceived] = useState(""),
    [mode, setMode] = useState<"cash" | "upi" | "card">("cash");
  const [cart, setCart] = useState<SaleItem[]>([]),
    [review, setReview] = useState(false),
    [saving, setSaving] = useState(false);
  const lock = useRef(false);
  function add(p: Product) {
    setCart((lines) => {
      const line = lines.find((l) => l.productId === p.id);
      if (!line)
        return [
          ...lines,
          {
            productId: p.id,
            product: p.name,
            quantity: 1,
            unit: p.unit,
            price: p.price,
            total: p.price,
          },
        ];
      return lines.map((l) =>
        l === line
          ? {
              ...l,
              quantity: l.quantity + 1,
              total: (l.quantity + 1) * l.price,
            }
          : l,
      );
    });
  }
  function edit(i: number, field: "quantity" | "price", value: number) {
    setCart((lines) =>
      lines.map((l, index) => {
        if (i !== index) return l;
        const next = { ...l, [field]: value };
        return { ...next, total: next.price * next.quantity };
      }),
    );
  }
  const total = cart.reduce((s, l) => s + l.total, 0),
    paid = Number(received);
  const valid =
    !!customer.trim() &&
    cart.length > 0 &&
    cart.every((l) => l.quantity > 0 && l.price > 0) &&
    paid >= 0 &&
    paid <= total;
  async function save() {
    if (lock.current || !valid) return;
    lock.current = true;
    setSaving(true);
    try {
      const sale = await addSale({
        customer: customer.trim(),
        items: cart,
        total,
        received: paid,
        outstanding: total - paid,
        status: paid === total ? "paid" : paid ? "partial" : "credit",
        paymentMode: mode,
      });
      navigate("sale-detail", { selectedSaleId: sale.id });
    } catch {
      setReview(false);
    } finally {
      lock.current = false;
      setSaving(false);
    }
  }
  return (
    <div className="pos">
      <header>
        <button onClick={onBack}>← Sales</button>
        <h1>New bill</h1>
      </header>
      <div className="pos-columns">
        <section>
          <Input
            label="Find a product"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
          <div className="product-grid">
            {products
              .filter((p) =>
                p.name.toLowerCase().includes(search.toLowerCase()),
              )
              .map((p) => (
                <button key={p.id} onClick={() => add(p)}>
                  <PackagePlus />
                  <strong>{p.name}</strong>
                  <span>
                    {fmt(p.price)} / {p.unit}
                  </span>
                  <small>
                    {p.quantity} {p.unit} in stock
                  </small>
                </button>
              ))}
          </div>
          {!products.length && <p>Add inventory to start a bill.</p>}
        </section>
        <section className="bill">
          <h2>
            <ShoppingBasket /> Current bill
          </h2>
          <Input
            label="Customer"
            list="bill-customers"
            value={customer}
            onChange={(e) => setCustomer(e.target.value)}
          />
          <datalist id="bill-customers">
            {customers.map((c) => (
              <option key={c.id} value={c.name} />
            ))}
          </datalist>
          {!cart.length && <p>Select a product to add it to the bill.</p>}
          {cart.map((l, i) => (
            <article key={l.product}>
              <div>
                <strong>{l.product}</strong>
                <button
                  aria-label={"Remove " + l.product}
                  onClick={() =>
                    setCart((lines) => lines.filter((_, n) => n !== i))
                  }
                >
                  <Trash2 size={17} />
                </button>
              </div>
              <div>
                <Input
                  type="number"
                  id={"qty" + i}
                  label={"Quantity (" + l.unit + ")"}
                  min="0"
                  step="any"
                  value={l.quantity || ""}
                  onChange={(e) => edit(i, "quantity", Number(e.target.value))}
                />
                <Input
                  type="number"
                  id={"rate" + i}
                  label="Unit price"
                  min="0"
                  step=".01"
                  value={l.price || ""}
                  onChange={(e) => edit(i, "price", Number(e.target.value))}
                />
              </div>
            </article>
          ))}
          <div className="bill-total">
            <span>Total</span>
            <strong>{fmt(total)}</strong>
          </div>
          <Input
            label="Amount received"
            type="number"
            min="0"
            step=".01"
            max={total}
            value={received}
            onChange={(e) => setReceived(e.target.value)}
          />
          <label>
            Payment method{" "}
            <select
              value={mode}
              onChange={(e) => setMode(e.target.value as typeof mode)}
            >
              {["cash", "upi", "card"].map((m) => (
                <option key={m} value={m}>
                  {m.toUpperCase()}
                </option>
              ))}
            </select>
          </label>
          <Button disabled={!valid} onClick={() => setReview(true)}>
            Review sale
          </Button>
        </section>
      </div>
      <Modal
        open={review}
        title="Confirm sale"
        onClose={() => {
          if (!saving) setReview(false);
        }}
      >
        <div className="receipt">
          <p>{customer}</p>
          {cart.map((l) => (
            <div key={l.product}>
              <span>
                {l.product} × {l.quantity} {l.unit}
              </span>
              <b>{fmt(l.total)}</b>
            </div>
          ))}
          <div>
            <strong>Total</strong>
            <strong>{fmt(total)}</strong>
          </div>
          <div>
            <span>Received · {mode.toUpperCase()}</span>
            {fmt(paid)}
          </div>
          <div>
            <span>Outstanding</span>
            {fmt(total - paid)}
          </div>
          <Button loading={saving} onClick={save}>
            Confirm sale
          </Button>
        </div>
      </Modal>
    </div>
  );
}

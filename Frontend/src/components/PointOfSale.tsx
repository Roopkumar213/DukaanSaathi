import {ProductVisual} from './ProductVisual';
import { useAuth } from "../context/AuthContext";
import { useEffect, useRef, useState } from "react";
import { ShoppingBasket, Trash2 } from "lucide-react";
import { fmt, useApp, type Product, type SaleItem } from "../store";
import { Button, Input, Modal } from "./ui";
export default function PointOfSale({ onBack }: { onBack: () => void }) {
  const { products: catalog, customers: buyers, addSale, navigate, showToast } = useApp();
  const { user } = useAuth();
  const [practice, setPractice] = useState(false);
  const products: Product[] = practice ? [{ id:"demo", name:"Sample rice", quantity:7, price:60, minStock:5, unit:"kg", category:"Grains", history:[] }] : catalog;
  const customers = practice ? [] : buyers;
  const [search, setSearch] = useState(""),
    [customer, setCustomer] = useState(""),
    [received, setReceived] = useState(""),
    [mode, setMode] = useState<"cash" | "upi" | "card">("cash");
  const [cart, setCart] = useState<SaleItem[]>([]),
    [review, setReview] = useState(false),
    [saving, setSaving] = useState(false);
  const lock = useRef(false);
  type Draft = {id:string; customer:string; cart:SaleItem[]; received:string; mode:typeof mode};
  const key = 'bills-v1/' + user?.shopId + '/' + user?.id;
  const [online,setOnline] = useState(navigator.onLine);
  const [draftId,setDraftId] = useState(()=>crypto.randomUUID() as string);
  const [drafts,setDrafts] = useState<Draft[]>(()=>{
    try {
      const saved = JSON.parse(sessionStorage.getItem(key) || '[]');
      return Array.isArray(saved) ? saved : [];
    } catch { return []; }
  });
  useEffect(()=>{
    const update = ()=>setOnline(navigator.onLine);
    window.addEventListener('online',update);
    window.addEventListener('offline',update);
    return ()=>{window.removeEventListener('online',update);window.removeEventListener('offline',update)};
  },[]);
  function persist(next:Draft[]) {
    try { sessionStorage.setItem(key,JSON.stringify(next)); setDrafts(next); return true; }
    catch { showToast('error','Could not update saved bills in this tab.'); return false; }
  }
  function resetBill(d?:Draft) {
    setCart(d?.cart ?? []); setReceived(d?.received ?? ''); setCustomer(d?.customer ?? '');
    setMode(d?.mode ?? 'cash'); setDraftId(d?.id ?? crypto.randomUUID()); setSearch('');
  }
  function park() {
    if (persist([...drafts.filter(d=>d.id!==draftId),{id:draftId,customer,cart,received,mode}])) resetBill();
  }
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
  const available = (line: SaleItem) => products.find(p=>p.id===line.productId)?.quantity ?? 0;
  const valid =
    !!customer.trim() &&
    cart.length > 0 &&
    cart.every((l) => l.quantity > 0 && l.quantity <= available(l) && l.price > 0) &&
    paid >= 0 &&
    paid <= total;
  async function save() {
    if (lock.current || !valid) return;
    if (practice) {
      setReview(false);
      showToast('success','Practice complete. No shop records changed.');
      resetBill();
      return;
    }
    if (!online) return;
    lock.current = true;
    setSaving(true);
    try {
      const sale = await addSale({
        draftId,
        customer: customer.trim(),
        items: cart,
        total,
        received: paid,
        outstanding: total - paid,
        status: paid === total ? "paid" : paid ? "partial" : "credit",
        paymentMode: mode,
      });
      if (drafts.some(d=>d.id===draftId)) persist(drafts.filter(d=>d.id!==draftId));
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
      <div className="space-y-2 my-3 text-sm">
        <button className="text-teal-800 underline disabled:opacity-50" disabled={!!cart.length || saving}
          onClick={()=>{setPractice(!practice); resetBill()}}>{practice ? 'Exit practice' : 'Try a practice bill'}</button>
        {practice ? <p role="status" className="bg-amber-100 p-3">Practice only. Sample products, no payments or stock changes.</p> : <>
          <p>{online ? 'Online' : 'Offline'} &middot; {drafts.length} unsent drafts in this tab. Closing the tab clears them. Review and confirm to sync.</p>
          <button className="text-teal-800 underline disabled:opacity-50" disabled={!cart.length || saving} onClick={park}>Save draft in this tab</button>
          {drafts.map(d=><div key={d.id} className="flex gap-3">
            <button className="underline" disabled={!!cart.length || saving} onClick={()=>resetBill(d)}>Resume {d.customer || 'unnamed bill'} ({d.cart.length} lines)</button>
            <button disabled={saving} onClick={()=>persist(drafts.filter(x=>x.id!==d.id))}>Discard</button>
          </div>)}
        </>}
      </div>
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
                <button disabled={p.quantity<=0} key={p.id} onClick={() => add(p)}>
                  <ProductVisual name={p.name} category={p.category} size={66}/><span>{p.quantity>0 ? "+ Add" : "Sold out"}</span>
                  <strong>{p.name}</strong>
                  <span>
                    {fmt(p.price)} / {p.unit}
                  </span>
                  <small>
                    {p.quantity} {p.unit} in stock {p.quantity<=p.minStock && <b className="text-amber-800">Low stock</b>}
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
                  max={available(l)}
                  error={l.quantity<=0 || l.quantity>available(l) ? 'Enter more than 0 and at most '+available(l)+' '+l.unit : undefined}
                  value={l.quantity || ""}
                  onChange={(e) => edit(i, "quantity", Number(e.target.value))}
                />
                <Input
                  type="number"
                  id={"rate" + i}
                  label="Unit price"
                  min="0"
                  step=".01"
                  error={l.price<=0 ? 'Enter a positive selling price' : undefined}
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
            error={paid<0 || paid>total ? 'Enter 0 to '+fmt(total)+'. Return any extra cash as change.' : undefined}
            hint={received==='' ? 'Blank means zero received. The full bill goes to Khata.' : undefined}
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
          {cart.length>0 && !customer.trim() && <p className="text-sm text-amber-800">Enter a customer name to review.</p>}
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
          <Button loading={saving} disabled={!valid || (!practice && !online)} onClick={save}>
            {practice ? "Finish practice" : online ? "Confirm sale" : "Reconnect to confirm"}
          </Button>
        </div>
      </Modal>
    </div>
  );
}

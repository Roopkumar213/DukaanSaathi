import { Capacitor, registerPlugin } from '@capacitor/core';
import { PurchasePanel, ClosingPanel } from './ShopDecisions';
import { useEffect, useRef } from 'react';
import { Printer, TrendingUp } from 'lucide-react';
import { useApp } from '../store';
import { useAuth } from '../context/AuthContext';
import type { AssistantResult } from '../hooks/useVoiceSession';

const currency = new Intl.NumberFormat('en-IN', {style:'currency', currency:'INR', maximumFractionDigits:2});
const money = (value: number) => currency.format(value);
type Props = { result: AssistantResult; busy: boolean; decide: (id:string, confirm:boolean) => void };

export default function AssistantCard({ result: r, busy, decide }: Props) {
  const {navigate} = useApp();
  const { user } = useAuth();
  const ref = useRef<HTMLElement>(null);
  useEffect(() => {
    ref.current?.scrollIntoView({block:'nearest', behavior:'smooth'});
  }, [r]);
  const panel = 'voice-review rounded-2xl border border-slate-200 bg-white p-5 text-slate-900 shadow-sm space-y-4 text-sm';
  if (r.kind === 'payment' || r.kind === 'navigate' || r.kind === 'repayment' || r.kind === 'repayment_saved') return null;
  if (r.kind === 'purchase') return <section ref={ref} className={panel}><PurchasePanel initial={r.budget} /></section>;
  if (r.kind === 'closing') return <section ref={ref} className={panel}><ClosingPanel initial={r.summary} /></section>;
  if (r.kind === 'report') {
    const percent = r.total ? Math.round(100 * r.received / r.total) : 0;
    return <section ref={ref} className={panel} aria-label="Daily shop report">
      <div className="flex items-center gap-2 text-teal-800"><TrendingUp size={19}/><h2 className="font-bold">Today at {user?.shopName || 'your shop'}</h2></div>
      <div className="rounded-xl bg-teal-900 text-white p-5">
        <p className="text-teal-100">Total sales</p>
        <p className="text-3xl font-bold tabular-nums">{money(r.total)}</p>
        <p className="mt-1 text-teal-100">{r.count} bills &middot; {money(r.count ? r.total/r.count : 0)} average bill</p>
        <div className="my-3 h-2 rounded-full bg-teal-700 overflow-hidden">
          <div className="h-full bg-emerald-300" style={{width:percent+'%'}}/>
        </div>
        <p>{percent}% collected on today's bills</p>
      </div>
      <div className="grid grid-cols-2 gap-3">
        <div className="bg-emerald-50 p-3 rounded-xl text-emerald-900">Received<strong className="block text-lg">{money(r.received)}</strong></div>
        <div className="bg-amber-50 p-3 rounded-xl text-amber-900">Credit at checkout<strong className="block text-lg">{money(r.due)}</strong></div>
      </div>
      <div className="flex gap-2 flex-wrap text-teal-800 font-semibold">
        <button className="p-2 underline" onClick={()=>navigate('sales')}>View bills</button>
        <button className="p-2 underline" onClick={()=>navigate('khata')}>Current balances</button>
        <button className="p-2 underline" onClick={()=>navigate('inventory',{action:'restock'})}>Review low stock</button>
      </div>
      <h3 className="font-semibold">Top products by sales</h3>
      {!r.top.length && <p>No sales recorded today.</p>}
      {r.top.map(row => <div key={row.name}>
        <div className="flex justify-between gap-3 mb-1"><span>{row.name}</span><b>{money(row.sales)}</b></div>
        <div className="h-1.5 bg-slate-100 rounded-full"><div className="h-full rounded-full bg-teal-600"
          style={{width:100*row.sales/(r.top[0].sales || 1)+'%'}}/></div>
      </div>)}
      <p className="border-t border-slate-100 pt-3">{r.lowCount ? 'Low stock ('+r.lowCount+')' : 'No low stock alerts'} {r.low.join(', ')}</p>
    </section>;
  }
  if (r.kind === 'stock_saved') return <section ref={ref} className={panel}>
    <h2 className="font-bold text-teal-800">Inventory updated</h2>
    <p>{r.product.name} &middot; {r.product.quantity} {r.product.unit} in stock &middot; {money(r.product.price)} / {r.product.unit}</p>
  </section>;
  if (r.kind === 'stock') {
    const d = r.draft;
    return <section ref={ref} className={panel}>
      <h2 className="font-bold text-lg">Add {d.quantity} {d.unit} of {d.name}</h2>
      <p>{d.previousPrice == null ? 'New product' : 'Current selling price '+money(d.previousPrice)+' / '+d.unit}</p>
      <p>{d.price == null ? 'Speak or type the selling price per '+d.unit+'.' : 'New selling price '+money(d.price)+' / '+d.unit}</p>
      <div className="flex gap-2">
        <button disabled={busy} onClick={()=>decide(d.id,false)} className="rounded-lg border p-3">Cancel</button>
        {d.price != null && <button disabled={busy} onClick={()=>decide(d.id,true)} className="rounded-lg bg-teal-800 text-white p-3">Confirm stock addition</button>}
      </div>
    </section>;
  }
  const b = r.bill;
  return <section ref={ref} className={panel+' merchant-receipt'}>
    <style>{'@media print {body * {visibility:hidden} .merchant-receipt,.merchant-receipt * {visibility:visible} .merchant-receipt {position:absolute;inset:0 auto auto 0;width:100%;box-shadow:none} .merchant-receipt button {display:none}}'}</style>
    <div className="flex justify-between items-center gap-3">
      <h2 className="font-bold text-lg">{user?.shopName || 'Sales receipt'}</h2>
      <button onClick={printBill} className="flex items-center gap-2 text-teal-800"><Printer size={16}/> Print / PDF</button>
    </div>
    <p className="text-slate-500">Bill #{b.id.slice(-8)} &middot; {new Date(b.createdAt).toLocaleString('en-IN')}</p>
    <p>Billed to <strong>{b.customerName}</strong></p>
    <div className="border-y border-dashed border-slate-300 py-3 space-y-2">
      {b.items.map((item,i)=><div key={i} className="flex justify-between gap-3">
        <div><b>{item.productName}</b><p>{item.quantity} {item.unit} &times; {money(item.unitPrice)}</p></div>
        <span>{money(item.totalPrice)}</span>
      </div>)}
    </div>
    <div className="flex justify-between font-bold text-lg"><span>Total</span>{money(b.totalAmount)}</div>
    <div className="flex justify-between"><span>Received ({b.paymentMode})</span>{money(b.receivedAmount)}</div>
    <div className="flex justify-between font-semibold"><span>Due at checkout</span>{money(b.outstandingAmount)}</div>
  </section>;
}

const printer = registerPlugin<{ print(): Promise<void> }>('ReceiptPrinter');
function printBill() {
  if (Capacitor.getPlatform() !== 'android') return window.print();
  void printer.print().catch(() => window.alert('Printing is unavailable on this device.'));
}

import Reports from "./Reports"
import React, { useState } from 'react';
import { useApp, fmt, fmtDate } from '../store';
import { Button, Card, KPICard, Badge, StatusBadge, Modal, EditableField, Spinner, Avatar } from '../components/ui';
import { aiApi } from '../api/aiApi';
import { useTranslation } from 'react-i18next';
import { useAuth } from '../context/AuthContext';

function getGreeting(t: (key: string) => string): string {
  const h = new Date().getHours();
  if (h < 12) return t('common.goodMorning');
  if (h < 17) return t('common.goodAfternoon');
  return t('common.goodEvening');
}

export default function Dashboard() {
  const { sales, products, customers, navigate, addSale, showToast,dataError,loadingData } = useApp();
  const { user } = useAuth();
  const { t } = useTranslation();
  const [voiceModal, setVoiceModal] = useState(false);
  const [voiceState, setVoiceState] = useState<'idle' | 'processing' | 'review' | 'success'>('idle');
  const [voiceInput, setVoiceInput] = useState('');
  const [paymentMode, setPaymentMode] = useState('');
  const [customerName, setCustomerName] = useState('');
  const [productName, setProductName] = useState('');
  const [quantity, setQuantity] = useState('1');
  const [unit, setUnit] = useState('kg');
  const [totalAmount, setTotalAmount] = useState('0');
  const [receivedAmount, setReceivedAmount] = useState('0');
  const [confirming, setConfirming] = useState(false);
  const [newSaleId, setNewSaleId] = useState<string | null>(null);

  const today = new Date();
  const todaySales = sales.filter(s => {
    const d = new Date(s.date);
    return d.getDate() === today.getDate() &&
           d.getMonth() === today.getMonth() &&
           d.getFullYear() === today.getFullYear();
  });

  const todayTotalSales = todaySales.reduce((acc, s) => acc + (s.total || 0), 0);
  const todayTransactionsCount = todaySales.length;
  const totalOutstandingKhata = customers.reduce((acc, c) => acc + (c.balance || 0), 0);
  const lowStockProducts = products.filter(p => p.quantity <= p.minStock);

  async function handleAiParse() {
    if (!voiceInput.trim()) {
      showToast('error', t('aiSale.description'));
      return;
    }
    setVoiceState('processing');
    try {
      const parsed = await aiApi.parseSale(voiceInput.trim());
      if (parsed.items?.length > 1) {
        setVoiceState('idle');
        return showToast('error', 'Quick sale supports one product at a time. Enter each separately.');
      }
      const item = parsed.items?.[0];
      const catalogue = products.find(p => p.name.toLowerCase() === item?.name?.trim().toLowerCase());
      setCustomerName(parsed.customerName ?? '');
      setProductName(item?.name ?? '');
      setQuantity(String(item?.quantity ?? ''));
      setUnit(item?.unit ?? '');
      setTotalAmount(catalogue && item?.quantity && item.unit?.toLowerCase() === catalogue.unit.toLowerCase()
        ? (item.quantity * catalogue.price).toFixed(2) : String(parsed.totalAmount ?? ''));
      setReceivedAmount(String(parsed.amountPaid ?? ''));
      setPaymentMode(parsed.paymentMode === 'UPI' ? 'upi' : parsed.paymentMode === 'CASH' ? 'cash' : '');
      setVoiceState('review');
    } catch (err: any) {
      showToast('error', err?.response?.data?.message || 'Failed to understand sale text.');
      setVoiceState('idle');
    }
  }

  async function handleConfirmSale() {
    if (confirming) return;
    const qtyNum = Number(quantity);
    const totalNum = Number(totalAmount);
    const recNum = Number(receivedAmount);
    const match = products.find(p => p.name.toLowerCase() === productName.trim().toLowerCase());
    if (!customerName.trim() || !match || match.unit.toLowerCase() !== unit.trim().toLowerCase()) {
      return showToast('error', 'Enter a customer, catalogue product and matching stock unit.');
    }
    if (![qtyNum, totalNum, recNum].every(Number.isFinite) || qtyNum <= 0 || totalNum <= 0 ||
        !receivedAmount.trim() || recNum < 0 || recNum > totalNum || (!paymentMode && recNum > 0)) {
      return showToast('error', 'Check quantity, total, amount received and payment mode. Enter 0 for full credit.');
    }
    if (qtyNum > match.quantity || totalNum !== Number((qtyNum * match.price).toFixed(2))) {
      return showToast('error', 'Check available stock and the catalogue total.');
    }
    const outstandingNum = totalNum - recNum;
    const unitPrice = match.price;
    setConfirming(true);
    try {

      const sale = await addSale({
        customer: customerName.trim(),
        items: [{
          product: match.name,
          productId: match.id,
          quantity: qtyNum,
          unit: match.unit,
          price: unitPrice,
          total: totalNum,
        }],
        total: totalNum,
        received: recNum,
        outstanding: outstandingNum,
        status: outstandingNum > 0 ? (recNum > 0 ? 'partial' : 'credit') : 'paid',
        paymentMode: paymentMode === 'upi' ? 'upi' : 'cash',
      });

      setNewSaleId(sale?.id || null);
      setVoiceState('success');
    } catch (err) {
      // toast shown by addSale
    } finally {
      setConfirming(false);
    }
  }

  function resetVoice() {
    if (confirming) return;
    setVoiceModal(false);
    setVoiceState('idle');
    setVoiceInput('');
    setPaymentMode('');
  }

  const recentSales = sales.slice(0, 5);

  return (
    <div className="shop-overview max-w-[1200px] mx-auto p-6 flex flex-col gap-6">
      {/* Header: time-of-day greeting */}
      <div className="overview-banner flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-semibold text-[#1C222B] tracking-tight">
            {getGreeting(t)}{user?.shopName ? `, ${user.shopName}` : ''}
          </h1>
          <small>{today.toLocaleDateString(undefined,{dateStyle:"full"})} · {products.length} products</small>
          <p className="text-sm text-[#64748B] mt-0.5">{t('dashboard.subtitle')}</p>
        </div>
        <div className="flex items-center gap-2.5">
          <Button size="md" variant="secondary" onClick={() => navigate('inventory')}>
            {t('dashboard.addStock')}
          </Button>
          <Button size="md" variant="primary" onClick={() => { setVoiceState('idle'); setVoiceModal(true); }}>
            {t('dashboard.quickSale')}
          </Button>
        </div>
      </div>

      {/* KPI Stats */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
        <KPICard
          label={t('dashboard.todaySales')}
          value={fmt(todayTotalSales)}
          sub={`${todayTransactionsCount} ${todayTransactionsCount === 1 ? t('dashboard.transaction') : t('dashboard.transactions')}`}
          icon={
            <svg className="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth="2" d="M13 7h8m0 0v8m0-8l-8 8-4-4-6 6" />
            </svg>
          }
          accent="default"
          onClick={() => navigate('sales')}
        />

        <KPICard
          label={t('dashboard.todayTransactions')}
          value={String(todayTransactionsCount)}
          sub={t('dashboard.recordedToday')}
          icon={
            <svg className="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth="2" d="M9 5H7a2 2 0 00-2 2v12a2 2 0 002 2h10a2 2 0 002-2V7a2 2 0 00-2-2h-2M9 5a2 2 0 002 2h2a2 2 0 002-2M9 5a2 2 0 012-2h2a2 2 0 012 2" />
            </svg>
          }
          accent="default"
          onClick={() => navigate('sales')}
        />

        <KPICard
          label={t('dashboard.outstandingKhata')}
          value={fmt(totalOutstandingKhata)}
          sub={`${customers.filter(c => c.balance > 0).length} ${t('dashboard.debtors')}`}
          icon={
            <svg className="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth="2" d="M12 8c-1.657 0-3 .895-3 2s1.343 2 3 2 3 .895 3 2-1.343 2-3 2m0-8c1.11 0 2.08.402 2.599 1M12 8V7m0 1v8m0 0v1m0-1c-1.11 0-2.08-.402-2.599-1M21 12a9 9 0 11-18 0 9 9 0 0118 0z" />
            </svg>
          }
          accent="warning"
          onClick={() => navigate('khata')}
        />

        <KPICard
          label={t('dashboard.lowStockItems')}
          value={`${lowStockProducts.length}`}
          sub={lowStockProducts.length > 0 ? t('dashboard.requiresReorder') : t('dashboard.adequatelyStocked')}
          icon={
            <svg className="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth="2" d="M12 9v2m0 4h.01m-6.938 4h13.856c1.54 0 2.502-1.667 1.732-3L13.732 4c-.77-1.333-2.694-1.333-3.464 0L3.34 16c-.77 1.333.192 3 1.732 3z" />
            </svg>
          }
          accent={lowStockProducts.length > 0 ? 'error' : 'success'}
          onClick={() => navigate('inventory')}
        />
      </div>

      {!loadingData&&!dataError&&!products.length&&<section className="panel flex items-center gap-4 flex-wrap">
<img width="90" height="90" alt="" src="/basket.webp"/>
<div className="flex-1"><h2>Set up your catalogue</h2><p className="text-sm">Choose your language in Settings, then add your first product or scan a stock list.</p></div>
<Button onClick={()=>navigate('add-product')}>Add product</Button><Button variant="secondary" onClick={()=>navigate('inventory',{action:'scan'})}>Scan stock list</Button>
</section>}
      {/* Quick Actions Strip */}
      <div className="bg-white border border-[#E2E5E9] rounded-[11px] p-4 flex flex-wrap items-center justify-between gap-3">
        <span className="text-xs uppercase font-semibold text-[#586270] tracking-wider">{t('dashboard.quickActions')}</span>
        <div className="flex flex-wrap items-center gap-2">
          <Button size="sm" variant="secondary" onClick={() => navigate('sales',{action:'bill'})}>
            {t('dashboard.recordSale')}
          </Button>
          <Button size="sm" variant="secondary" onClick={() => navigate('add-product')}>
            {t('dashboard.addProduct')}
          </Button>
          <Button size="sm" variant="secondary" onClick={() => navigate('payments',{action:'payment'})}>
            {t('dashboard.recordPayment')}
          </Button>
          <Button size="sm" variant="secondary" onClick={()=>navigate('khata',{action:'customer'})}>Add customer</Button>
          <Button size="sm" variant="secondary" onClick={()=>navigate('inventory',{action:'scan'})}>Scan stock list</Button>
          <Button size="sm" variant="secondary" onClick={() => navigate('ai-assistant')}>
            {t('dashboard.askAI')}
          </Button>
        </div>
      </div><Reports compact/>

      {/* Main Grid: Recent Sales & Low Stock */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        {/* Recent Sales (2 cols) */}
        <div className="lg:col-span-2">
          <Card padding="none">
            <div className="px-5 py-4 border-b border-[#E2E5E9] flex items-center justify-between">
              <h3 className="text-sm font-semibold text-[#1C222B]">{t('dashboard.recentSales')}</h3>
              <button
                onClick={() => navigate('sales')}
                className="text-xs font-semibold text-[#273440] hover:text-[#151C23] transition-colors cursor-pointer"
              >
                {t('dashboard.viewAllSales')}
              </button>
            </div>

            {recentSales.length === 0 ? (
              <div className="p-10 text-center">
                <p className="text-sm font-medium text-[#1C222B] mb-1">{t('dashboard.noSalesYet')}</p>
                <p className="text-xs text-[#586270] max-w-sm mx-auto mb-4">
                  {t('dashboard.noSalesDesc')}
                </p>
                <Button size="sm" variant="primary" onClick={() => navigate('sales')}>
                  {t('dashboard.addFirstSale')}
                </Button>
              </div>
            ) : (
              <div className="divide-y divide-[#F2F4F6]">
                {recentSales.map((sale) => (
                  <div
                    key={sale.id}
                    onClick={() => navigate('sale-detail', { selectedSaleId: sale.id })}
                    className="p-4 hover:bg-[#F6F7F9] transition-colors cursor-pointer flex items-center justify-between"
                  >
                    <div>
                      <div className="flex items-center gap-2">
                        <span className="text-sm font-semibold text-[#1C222B]">{sale.customer}</span>
                        <StatusBadge status={sale.status} />
                      </div>
                      <p className="text-xs text-[#586270] mt-1">
                        {sale.items.map(i => `${i.quantity} ${i.unit} ${i.product}`).join(', ')}
                      </p>
                      <p className="text-[11px] text-[#646F7C] mt-0.5">{fmtDate(sale.date)}</p>
                    </div>
                    <div className="text-right">
                      <p className="text-base font-bold text-[#1C222B]">{fmt(sale.total)}</p>
                      {sale.outstanding > 0 ? (
                        <p className="text-xs font-medium text-[#B45309]">{t('dashboard.dueLabel')} {fmt(sale.outstanding)}</p>
                      ) : (
                        <p className="text-xs text-[#15803D]">{t('dashboard.paidInFull')}</p>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </Card>
        </div>

        {/* Low Stock Alert */}
        <div className="lg:col-span-1">
          <Card padding="none">
            <div className="px-5 py-4 border-b border-[#E2E5E9] flex items-center justify-between">
              <h3 className="text-sm font-semibold text-[#1C222B]">{t('dashboard.inventoryAlerts')}</h3>
              <button
                onClick={() => navigate('inventory')}
                className="text-xs font-semibold text-[#273440] hover:text-[#151C23] transition-colors cursor-pointer"
              >
                {t('dashboard.manageStock')}
              </button>
            </div>

            {lowStockProducts.length === 0 ? (
              <div className="p-8 text-center">
                <div className="w-10 h-10 rounded-full bg-[#DCFCE7] text-[#15803D] flex items-center justify-center mx-auto mb-2.5">
                  <svg className="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth="2" d="M5 13l4 4L19 7" />
                  </svg>
                </div>
                <p className="text-xs font-medium text-[#1C222B]">{t('dashboard.stockHealthy')}</p>
                <p className="text-[11px] text-[#646F7C] mt-1">
                  {products.length === 0 ? t('dashboard.noProductsAdded') : t('dashboard.noLowStock')}
                </p>
              </div>
            ) : (
              <div className="divide-y divide-[#F2F4F6]">
                {lowStockProducts.map((p) => (
                  <div
                    key={p.id}
                    onClick={() => navigate('product-detail', { selectedProductId: p.id })}
                    className="p-3.5 hover:bg-[#F6F7F9] transition-colors cursor-pointer flex items-center justify-between"
                  >
                    <div>
                      <p className="text-sm font-medium text-[#1C222B]">{p.name}</p>
                      <p className="text-xs text-[#646F7C]">{t('dashboard.minRequired')}: {p.minStock} {p.unit}</p>
                    </div>
                    <Badge variant="error">{p.quantity} {p.unit} {t('dashboard.left')}</Badge>
                  </div>
                ))}
              </div>
            )}
          </Card>
        </div>
      </div>

      {/* Recent Khata Activity */}
      {customers.filter(c => c.balance > 0).length > 0 && (
        <Card padding="none">
          <div className="px-5 py-4 border-b border-[#E2E5E9] flex items-center justify-between">
            <h3 className="text-sm font-semibold text-[#1C222B]">{t('dashboard.recentKhata')}</h3>
            <button
              onClick={() => navigate('khata')}
              className="text-xs font-semibold text-[#273440] hover:text-[#151C23] transition-colors cursor-pointer"
            >
              {t('dashboard.viewAllKhata')}
            </button>
          </div>
          <div className="divide-y divide-[#F2F4F6]">
            {customers
              .filter(c => c.balance > 0)
              .sort((a, b) => b.balance - a.balance)
              .slice(0, 5)
              .map(c => (
                <div
                  key={c.id}
                  onClick={() => navigate('customer-detail', { selectedCustomerId: c.id })}
                  className="flex items-center justify-between px-5 py-3 hover:bg-[#F6F7F9] cursor-pointer transition-colors"
                >
                  <div className="flex items-center gap-3">
                    <Avatar name={c.name} size="sm" />
                    <span className="text-sm font-medium text-[#1C222B]">{c.name}</span>
                  </div>
                  <div className="text-right">
                    <p className="text-sm font-semibold text-[#B45309]">{fmt(c.balance)}</p>
                    <p className="text-xs text-[#646F7C]">{t('khata.statusOutstanding')}</p>
                  </div>
                </div>
              ))
            }
          </div>
        </Card>
      )}

      {/* AI Quick Voice Sale Modal */}
      <Modal open={voiceModal} title={t('aiSale.modalTitle')} onClose={resetVoice} width="md">
          {voiceState === 'idle' && (
            <div className="space-y-4">
              <p className="text-xs text-[#586270]">
                {t('aiSale.description')}
              </p>
              <textarea
                rows={3}
                value={voiceInput}
                onChange={(e) => setVoiceInput(e.target.value)}
                placeholder={t('aiSale.placeholder')}
                className="w-full text-sm border border-[#E2E5E9] rounded-[11px] p-3 text-[#1C222B] focus:outline-none focus:border-[#273440] resize-none"
              />
              <div className="flex items-center justify-end gap-2 pt-2">
                <Button variant="secondary" size="sm" onClick={resetVoice}>
                  {t('common.cancel')}
                </Button>
                <Button variant="primary" size="sm" onClick={handleAiParse}>
                  {t('aiSale.parseSale')}
                </Button>
              </div>
            </div>
          )}

          {voiceState === 'processing' && (
            <div className="py-8 flex flex-col items-center gap-3">
              <Spinner size={28} />
              <p className="text-xs text-[#586270] font-medium">{t('aiSale.extracting')}</p>
            </div>
          )}

          {voiceState === 'review' && (
            <div className="space-y-4">
              <div className="p-3 bg-[#EFF3F6] border border-[#D4DCE3] rounded-[11px] text-xs text-[#273440]">
                {t('aiSale.reviewNote')}
              </div>

              <div className="space-y-3 border border-[#E2E5E9] rounded-[11px] p-3 bg-white">
                <label className="block text-sm">Payment mode
                  <select className="ml-2 rounded border p-2" value={paymentMode} onChange={event => setPaymentMode(event.target.value)}>
                    <option value="">Select if paid</option>
                    <option value="cash">Cash</option>
                    <option value="upi">UPI</option>
                  </select>
                </label>
                <EditableField label={t('aiSale.customer')} value={customerName} onChange={setCustomerName} />
                <EditableField label={t('aiSale.product')} value={productName} onChange={setProductName} />
                <div className="grid grid-cols-2 gap-2">
                  <EditableField label={t('aiSale.quantity')} value={quantity} onChange={setQuantity} />
                  <EditableField label={t('aiSale.unit')} value={unit} onChange={setUnit} />
                </div>
                <div className="grid grid-cols-2 gap-2">
                  <EditableField label={t('aiSale.totalRupee')} value={totalAmount} onChange={setTotalAmount} />
                  <EditableField label={t('aiSale.paidRupee')} value={receivedAmount} onChange={setReceivedAmount} />
                </div>
              </div>

              <div className="flex items-center justify-between text-xs text-[#586270] pt-2 border-t border-[#F2F4F6]">
                <span>{t('aiSale.calculatedDue')} <strong>{fmt(Math.max(0, (parseFloat(totalAmount) || 0) - (parseFloat(receivedAmount) || 0)))}</strong></span>
                <div className="flex gap-2">
                  <Button variant="secondary" size="sm" onClick={() => setVoiceState('idle')}>
                    {t('common.back')}
                  </Button>
                  <Button variant="primary" size="sm" onClick={handleConfirmSale} loading={confirming}>
                    {t('aiSale.confirmAndRecord')}
                  </Button>
                </div>
              </div>
            </div>
          )}

          {voiceState === 'success' && (
            <div className="py-6 text-center space-y-4">
              <div className="w-12 h-12 rounded-full bg-[#DCFCE7] text-[#15803D] flex items-center justify-center mx-auto">
                <svg className="w-6 h-6" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                  <path strokeLinecap="round" strokeLinejoin="round" strokeWidth="2" d="M5 13l4 4L19 7" />
                </svg>
              </div>
              <div>
                <h4 className="text-base font-bold text-[#1C222B]">{t('aiSale.saleCommitted')}</h4>
                <p className="text-xs text-[#586270] mt-1">{t('aiSale.saleCommittedDesc')}</p>
              </div>
              <div className="flex justify-center gap-2 pt-2">
                <Button variant="secondary" size="sm" onClick={resetVoice}>
                  {t('common.close')}
                </Button>
                <Button
                  variant="primary"
                  size="sm"
                  onClick={() => {
                    resetVoice();
                    if (newSaleId) navigate('sale-detail', { selectedSaleId: newSaleId });
                    else navigate('sales');
                  }}
                >
                  {t('aiSale.viewReceipt')}
                </Button>
              </div>
            </div>
          )}
        </Modal>
    </div>
  );
}

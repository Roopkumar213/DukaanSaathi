import PointOfSale from '../components/PointOfSale';
import { useState } from 'react';
import { useApp, fmt, fmtDate, Sale } from '../store';
import { Button, Card, StatusBadge, Badge, SectionHeader, Tabs, EmptyState } from '../components/ui';
import { useTranslation } from 'react-i18next';

type Filter = 'today' | 'week' | 'month' | 'all';

function filterSales(sales: Sale[], filter: Filter): Sale[] {
  const now = new Date();
  return sales.filter(s => {
    const d = s.date;
    if (filter === 'today') return d.getDate() === now.getDate() && d.getMonth() === now.getMonth() && d.getFullYear() === now.getFullYear();
    if (filter === 'week') return now.getTime() - d.getTime() < 7 * 86400000;
    if (filter === 'month') return d.getMonth() === now.getMonth() && d.getFullYear() === now.getFullYear();
    return true;
  });
}

export default function Sales() {
  const { sales, navigate } = useApp();
  const { t } = useTranslation();
  const [filter, setFilter] = useState<Filter>('today');
  const [showManual, setShowManual] = useState(false);

  const filtered = filterSales(sales, filter);
  const total = filtered.reduce((a, s) => a + s.total, 0);
  const received = filtered.reduce((a, s) => a + s.received, 0);
  const credit = filtered.reduce((a, s) => a + s.outstanding, 0);

  if (showManual) return <PointOfSale onBack={() => setShowManual(false)} />;

  return (
    <div className="sales-view max-w-[1200px] mx-auto p-6 flex flex-col gap-6">
      <SectionHeader
        title={t('sales.title')}
        action={
          <div className="flex gap-2">

            <Button onClick={() => setShowManual(true)}>
              <svg width="14" height="14" viewBox="0 0 14 14" fill="none"><path d="M7 1v12M1 7h12" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" /></svg>
              {t('sales.newSale')}
            </Button>
          </div>
        }
      />

      {/* Summary */}
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        <Card padding="sm">
          <p className="text-xs text-[#64748B] font-medium">{t('sales.salesTotal')}</p>
          <p className="text-2xl font-semibold text-[#0F172A] mt-1">{fmt(total)}</p>
        </Card>
        <Card padding="sm">
          <p className="text-xs text-[#64748B] font-medium">{t('sales.transactionsCount')}</p>
          <p className="text-2xl font-semibold text-[#0F172A] mt-1">{filtered.length}</p>
        </Card>
        <Card padding="sm">
          <p className="text-xs text-[#64748B] font-medium">{t('sales.onCredit')}</p>
          <p className="text-2xl font-semibold text-[#B45309] mt-1">{fmt(credit)}</p>
        </Card>
      </div>

      {/* Filter tabs */}
      <div className="flex items-center justify-between">
        <Tabs
          tabs={[
            { id: 'today', label: t('sales.filterToday') },
            { id: 'week', label: t('sales.filterWeek') },
            { id: 'month', label: t('sales.filterMonth') },
            { id: 'all', label: t('sales.filterAll') },
          ]}
          active={filter}
          onChange={id => setFilter(id as Filter)}
        />
      </div>

      <p className="text-sm text-slate-700">Received and due reflect checkout. See Khata for balances after repayments.</p>
      {/* Sales table */}
      {filtered.length === 0 ? (
        <EmptyState
          icon={<svg width="20" height="20" viewBox="0 0 20 20" fill="none"><path d="M2 10l6 6 10-10" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" /></svg>}
          title={t('sales.noSalesYet')}
          description={t('sales.noSalesDesc')}
          action={<Button onClick={() => setShowManual(true)}>{t('sales.recordSale')}</Button>}
        />
      ) : (
        <Card padding="none">
          {/* Table header */}
          <div className="hidden md:grid grid-cols-[100px_1fr_1fr_100px_90px_90px] gap-4 px-5 py-3 border-b border-[#E2E8F0] text-xs font-semibold text-[#64748B] uppercase tracking-wider">
            <span>{t('sales.time')}</span>
            <span>{t('sales.customer')}</span>
            <span>{t('sales.items')}</span>
            <span className="text-right">{t('sales.amount')}</span>
            <span className="text-right">{t('sales.received')}</span>
            <span className="text-right">{t('sales.status')}</span>
          </div>
          <div className="divide-y divide-[#F1F5F9]">
            {filtered.map(sale => (
              <button
                key={sale.id}
                onClick={() => navigate('sale-detail', { selectedSaleId: sale.id })}
                className="w-full hover:bg-teal-50 focus-visible:ring-2 focus-visible:ring-teal-700 transition-colors text-left cursor-pointer"
              >
                {/* Desktop row */}
                <div className="hidden md:grid grid-cols-[100px_1fr_1fr_100px_90px_90px] gap-4 px-5 py-3.5 items-center">
                  <span className="text-sm text-[#64748B]">{fmtDate(sale.date)}</span>
                  <div className="flex items-center gap-2.5 min-w-0">
                    <div className="w-7 h-7 rounded-full bg-[#1E40AF] flex items-center justify-center text-white text-xs font-semibold flex-shrink-0">
                      {sale.customer[0]?.toUpperCase() || 'C'}
                    </div>
                    <span className="text-sm font-medium text-[#0F172A] truncate">{sale.customer}</span>
                  </div>
                  <span className="text-sm text-[#64748B] truncate">
                    {sale.items.map(i => `${i.product} × ${i.quantity}${i.unit}`).join(', ')}
                  </span>
                  <span className="text-sm font-semibold text-[#0F172A] text-right">{fmt(sale.total)}</span>
                  <span className="text-sm text-[#475569] text-right">{fmt(sale.received)}</span>
                  <div className="flex justify-end">
                    <StatusBadge status={sale.status} />
                  </div>
                </div>
                {/* Mobile card (Section 14: Convert complex tables into readable mobile rows/cards) */}
                <div className="md:hidden p-4 flex flex-col gap-2">
                  <div className="flex items-center justify-between">
                    <div className="flex items-center gap-2 min-w-0">
                      <div className="w-7 h-7 rounded-full bg-[#1E40AF] flex items-center justify-center text-white text-xs font-semibold flex-shrink-0">
                        {sale.customer[0]?.toUpperCase() || 'C'}
                      </div>
                      <span className="text-sm font-semibold text-[#0F172A] truncate">{sale.customer}</span>
                    </div>
                    <span className="text-sm font-bold text-[#0F172A]">{fmt(sale.total)}</span>
                  </div>
                  <p className="text-xs text-[#64748B] truncate">
                    {sale.items.length} {sale.items.length === 1 ? 'item' : 'items'} ({sale.items.map(i => `${i.quantity}${i.unit} ${i.product}`).join(', ')}) · {fmtDate(sale.date)}
                  </p>
                  <div className="flex items-center justify-between pt-1 border-t border-[#F1F5F9] text-xs">
                    <div className="flex items-center gap-3">
                      <span className="text-[#64748B]">{t('sales.received')}: <strong className="text-[#15803D]">{fmt(sale.received)}</strong></span>
                      {sale.outstanding > 0 && (
                        <span className="text-[#64748B]">Due: <strong className="text-[#B45309]">{fmt(sale.outstanding)}</strong></span>
                      )}
                    </div>
                    <StatusBadge status={sale.status} />
                  </div>
                </div>
              </button>
            ))}
          </div>
        </Card>
      )}
    </div>
  );
}

// ── Manual Sale Form ──────────────────────────────────────────────────────────

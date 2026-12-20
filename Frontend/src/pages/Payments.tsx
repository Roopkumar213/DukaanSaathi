import React, { useState, useEffect } from 'react';
import { useApp, fmt, fmtDate } from '../store';
import { paymentsApi, PaymentDto } from '../api/paymentsApi';
import { customersApi, CustomerDto } from '../api/customersApi';
import { Button, Card, SectionHeader, Badge, Modal } from '../components/ui';

export default function Payments() {
  const { showToast, refreshData } = useApp();
  const [payments, setPayments] = useState<PaymentDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  // Record Payment modal state
  const [showModal, setShowModal] = useState(false);
  const [customers, setCustomers] = useState<CustomerDto[]>([]);
  const [selectedCustomerId, setSelectedCustomerId] = useState('');
  const [amount, setAmount] = useState('');
  const [mode, setMode] = useState('CASH');
  const [note, setNote] = useState('');
  const [submitting, setSubmitting] = useState(false);

  async function fetchPayments() {
    try {
      setLoading(true);
      setError(null);
      const data = await paymentsApi.getPayments();
      setPayments(data);
    } catch (err: any) {
      setError(err?.response?.data?.message || 'Failed to load payments.');
    } finally {
      setLoading(false);
    }
  }

  async function openRecordModal() {
    setShowModal(true);
    try {
      const custList = await customersApi.getCustomers(false);
      setCustomers(custList);
      if (custList.length > 0 && !selectedCustomerId) {
        setSelectedCustomerId(custList[0].id);
      }
    } catch (err) {
      showToast('error', 'Failed to load customers for payment.');
    }
  }

  async function handleRecordPayment(e: React.FormEvent) {
    e.preventDefault();
    if (!selectedCustomerId) {
      showToast('error', 'Please select a customer.');
      return;
    }
    const numAmount = parseFloat(amount);
    if (isNaN(numAmount) || numAmount <= 0) {
      showToast('error', 'Please enter a valid payment amount greater than ₹0.');
      return;
    }

    try {
      setSubmitting(true);
      await customersApi.recordPayment(selectedCustomerId, {
        amount: numAmount,
        paymentMode: mode,
        note: note.trim() || undefined,
      });
      showToast('success', `Recorded payment of ${fmt(numAmount)} successfully!`);
      setShowModal(false);
      setAmount('');
      setNote('');
      await fetchPayments();
      await refreshData();
    } catch (err: any) {
      showToast('error', err?.response?.data?.message || 'Failed to record payment.');
    } finally {
      setSubmitting(false);
    }
  }

  useEffect(() => {
    fetchPayments();
  }, []);

  const totalCollected = payments.reduce((acc, p) => acc + (Number(p.amount) || 0), 0);
  const selectedCustomer = customers.find(c => c.id === selectedCustomerId);

  return (
    <div className="max-w-[1000px] mx-auto p-6 flex flex-col gap-6">
      <SectionHeader
        title="Payments"
        action={
          <Button variant="primary" size="sm" onClick={openRecordModal}>
            + Record Payment
          </Button>
        }
      />

      {/* Metrics */}
      <div className="ledger-strip grid grid-cols-1 sm:grid-cols-2">
        <Card padding="md">
          <p className="text-xs uppercase font-medium text-[#596E65] tracking-wider">Total Received</p>
          <p className="text-3xl font-bold text-[#15803D] mt-1">{fmt(totalCollected)}</p>
          <p className="text-xs text-[#687C73] mt-1">{payments.length} transaction{payments.length === 1 ? '' : 's'} recorded</p>
        </Card>
        <Card padding="md">
          <p className="text-xs uppercase font-medium text-[#596E65] tracking-wider">Recorded Modes</p>
          <div className="flex items-center gap-2 mt-2 flex-wrap">
            {['CASH', 'UPI', 'CARD'].map(m => {
              const count = payments.filter(p => p.paymentMode?.toUpperCase() === m).length;
              return (
                <span key={m} className="px-2.5 py-1 text-xs font-semibold rounded-[6px] bg-[#F6F5EF] text-[#304C42] border border-[#DFE3DA]">
                  {m}: {count}
                </span>
              );
            })}
          </div>
        </Card>
      </div>

      {/* Payments Table */}
      <Card padding="none">
        <div className="px-5 py-4 border-b border-[#DFE3DA] flex items-center justify-between">
          <h3 className="text-sm font-semibold text-[#162F29]">Transaction History</h3>
          <span className="text-xs text-[#596E65]">{payments.length} total</span>
        </div>

        {loading ? (
          <div className="p-8 text-center text-sm text-[#596E65]">Loading payment records...</div>
        ) : error ? (
          <div className="p-8 text-center text-sm text-[#DC2626] bg-[#FEE2E2]/50">{error}</div>
        ) : payments.length === 0 ? (
          <div className="p-12 text-center">
            <div className="w-11 h-11 rounded-[11px] bg-[#EDF0E9] text-[#687C73] flex items-center justify-center mx-auto mb-3">
              <svg className="w-6 h-6" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth="1.8" d="M12 8c-1.657 0-3 .895-3 2s1.343 2 3 2 3 .895 3 2-1.343 2-3 2m0-8c1.11 0 2.08.402 2.599 1M12 8V7m0 1v8m0 0v1m0-1c-1.11 0-2.08-.402-2.599-1M21 12a9 9 0 11-18 0 9 9 0 0118 0z" />
              </svg>
            </div>
            <h4 className="text-sm font-semibold text-[#162F29] mb-1">No payments recorded yet</h4>
            <p className="text-xs text-[#596E65] max-w-sm mx-auto mb-4">
              Payments from completed sales and Khata repayments will appear here as transactions occur.
            </p>
            <Button size="sm" variant="secondary" onClick={openRecordModal}>
              Record First Payment
            </Button>
          </div>
        ) : (
          <>
            {/* Desktop Table */}
            <div className="hidden md:block overflow-x-auto">
              <table className="w-full text-left text-sm text-[#162F29]">
                <thead className="bg-[#F6F5EF] border-b border-[#DFE3DA] text-xs font-semibold text-[#596E65] uppercase tracking-wider">
                  <tr>
                    <th className="py-3 px-5">Date &amp; Time</th>
                    <th className="py-3 px-5">Customer</th>
                    <th className="py-3 px-5">Mode</th>
                    <th className="py-3 px-5">Remarks</th>
                    <th className="py-3 px-5 text-right">Amount</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#EDF0E9]">
                  {payments.map((p) => (
                    <tr key={p.id} className="hover:bg-[#F6F5EF] transition-colors">
                      <td className="py-3.5 px-5 text-xs text-[#596E65] whitespace-nowrap">
                        {p.createdAt ? fmtDate(new Date(p.createdAt)) : '—'}
                      </td>
                      <td className="py-3.5 px-5 font-medium text-[#162F29]">
                        {p.customerName || 'Direct / Walk-in'}
                      </td>
                      <td className="py-3.5 px-5">
                        <span className="inline-block px-2 py-0.5 rounded-[4px] text-xs font-semibold uppercase bg-[#EDF0E9] text-[#304C42] border border-[#DFE3DA]">
                          {p.paymentMode || 'CASH'}
                        </span>
                      </td>
                      <td className="py-3.5 px-5 text-xs text-[#596E65]">
                        {p.note || (p.saleId ? `Sale #${p.saleId.substring(0, 8)}` : 'Khata repayment')}
                      </td>
                      <td className="py-3.5 px-5 text-right font-semibold text-[#15803D]">
                        +{fmt(p.amount)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            {/* Mobile Card List (Section 14) */}
            <div className="md:hidden divide-y divide-[#EDF0E9]">
              {payments.map((p) => (
                <div key={p.id} className="p-4 flex flex-col gap-2">
                  <div className="flex items-center justify-between">
                    <span className="text-sm font-semibold text-[#162F29]">{p.customerName || 'Direct / Walk-in'}</span>
                    <span className="text-sm font-bold text-[#15803D]">+{fmt(p.amount)}</span>
                  </div>
                  <div className="flex items-center justify-between text-xs text-[#596E65]">
                    <span>{p.createdAt ? fmtDate(new Date(p.createdAt)) : '—'}</span>
                    <span className="inline-block px-2 py-0.5 rounded-[4px] font-semibold uppercase bg-[#EDF0E9] text-[#304C42] border border-[#DFE3DA]">
                      {p.paymentMode || 'CASH'}
                    </span>
                  </div>
                  {(p.note || p.saleId) && (
                    <p className="text-xs text-[#687C73]">
                      {p.note || `Sale #${p.saleId?.substring(0, 8)}`}
                    </p>
                  )}
                </div>
              ))}
            </div>
          </>
        )}
      </Card>

      {/* Record Payment Modal */}
      <Modal open={showModal} title="Record Customer Payment" onClose={() => setShowModal(false)}>
          <form onSubmit={handleRecordPayment} className="space-y-4">
            <div>
              <label className="block text-xs font-medium text-[#304C42] mb-1">
                Select Customer <span className="text-[#DC2626]">*</span>
              </label>
              {customers.length === 0 ? (
                <div className="text-xs text-[#596E65] bg-[#F6F5EF] p-2.5 rounded-[11px] border border-[#DFE3DA]">
                  No customers found. Add a customer first in Customers / Khata.
                </div>
              ) : (
                <select
                  value={selectedCustomerId}
                  onChange={(e) => setSelectedCustomerId(e.target.value)}
                  className="w-full text-sm border border-[#DFE3DA] rounded-[11px] px-3 py-2 bg-white text-[#162F29] focus:outline-none focus:border-[#12634F]"
                  required
                >
                  {customers.map((c) => (
                    <option key={c.id} value={c.id}>
                      {c.name} {c.phone ? `(${c.phone})` : ''} — Outstanding: {fmt(c.balance)}
                    </option>
                  ))}
                </select>
              )}
            </div>

            {selectedCustomer && (
              <div className="p-3 bg-[#FEF3C7] border border-[#FDE68A] rounded-[11px] flex items-center justify-between text-xs text-[#92400E]">
                <span>Current Outstanding Due:</span>
                <span className="font-bold text-sm text-[#B45309]">{fmt(selectedCustomer.balance)}</span>
              </div>
            )}

            <div>
              <label className="block text-xs font-medium text-[#304C42] mb-1">
                Amount Received (₹) <span className="text-[#DC2626]">*</span>
              </label>
              <input
                type="number"
                step="0.01"
                min="0.01"
                value={amount}
                onChange={(e) => setAmount(e.target.value)}
                placeholder="e.g. 500"
                className="w-full text-sm border border-[#DFE3DA] rounded-[11px] px-3 py-2 text-[#162F29] focus:outline-none focus:border-[#12634F]"
                required
              />
            </div>

            <div>
              <label className="block text-xs font-medium text-[#304C42] mb-1">Payment Method</label>
              <div className="grid grid-cols-3 gap-2">
                {['CASH', 'UPI', 'CARD'].map((m) => (
                  <button
                    key={m}
                    type="button"
                    onClick={() => setMode(m)}
                    className={`py-2 px-3 text-xs font-semibold rounded-[11px] border transition-colors cursor-pointer ${
                      mode === m
                        ? 'bg-[#12634F] text-white border-[#12634F]'
                        : 'bg-white text-[#304C42] border-[#DFE3DA] hover:border-[#ACD3BE]'
                    }`}
                  >
                    {m}
                  </button>
                ))}
              </div>
            </div>

            <div>
              <label className="block text-xs font-medium text-[#304C42] mb-1">Note / Reference (Optional)</label>
              <input
                type="text"
                value={note}
                onChange={(e) => setNote(e.target.value)}
                placeholder="e.g. GPay ref #1234 or partial repayment"
                className="w-full text-sm border border-[#DFE3DA] rounded-[11px] px-3 py-2 text-[#162F29] focus:outline-none focus:border-[#12634F]"
              />
            </div>

            <div className="flex items-center justify-end gap-2 pt-3 border-t border-[#EDF0E9]">
              <Button type="button" variant="secondary" size="sm" onClick={() => setShowModal(false)}>
                Cancel
              </Button>
              <Button
                type="submit"
                variant="primary"
                size="sm"
                disabled={submitting || customers.length === 0}
              >
                {submitting ? 'Recording...' : 'Save Payment'}
              </Button>
            </div>
          </form>
        </Modal>
    </div>
  );
}

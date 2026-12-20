import { useEffect, useState } from 'react';
import { customersApi, CustomerDetailDto } from '../api/customersApi';
import { Customer, fmt } from '../store';
import { Button, Card } from './ui';

export function CustomerLedger({ customer }: { customer: Customer }) {
  const [detail, setDetail] = useState<CustomerDetailDto>();
  const [failed, setFailed] = useState(false);
  const [retry, setRetry] = useState(0);

  // The store replaces the customer after a saved repayment or sale.
  useEffect(() => {
    let active = true;
    setFailed(false);
    setDetail(undefined);
    customersApi.getCustomerDetail(customer.id)
      .then(data => { if (active) setDetail(data); })
      .catch(() => { if (active) setFailed(true); });
    return () => { active = false; };
  }, [customer, retry]);

  return (
    <Card padding="none">
      <h3 className="px-5 py-4 text-sm font-semibold">Transaction history</h3>
      {failed ? (
        <div role="alert" className="px-5 pb-4 text-sm">
          Could not load the ledger. <Button size="sm" onClick={() => setRetry(n => n + 1)}>Retry</Button>
        </div>
      ) : !detail ? <p role="status" className="px-5 pb-4">Loading ledger…</p> :
        detail.transactions.length === 0 ? <p className="px-5 pb-4 text-sm">No transactions yet</p> :
        detail.transactions.map(entry => {
          const repayment = entry.type === 'DEBIT';
          return (
            <div key={entry.id} className="flex items-center justify-between gap-4 border-t border-slate-200 px-5 py-3 text-sm">
              <div>
                <p className="font-semibold">{repayment ? 'Repayment' : entry.type === 'SALE' ? 'Credit sale' : 'Credit'}</p>
                {entry.note && <p>{entry.note}</p>}
                <time className="text-xs opacity-75" dateTime={entry.createdAt}>{new Date(entry.createdAt).toLocaleString('en-IN')}</time>
              </div>
              <div className="text-right">
                <p className={repayment ? 'text-green-700' : 'text-orange-700'}>{repayment ? '−' : '+'}{fmt(entry.amount)}</p>
                <p className="text-xs">Balance {fmt(entry.balanceAfter)}</p>
              </div>
            </div>
          );
        })}
    </Card>
  );
}

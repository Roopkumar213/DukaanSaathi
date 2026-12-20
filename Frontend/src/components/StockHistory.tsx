import { useEffect, useState } from 'react';
import { apiClient } from '../api/client';
import { Product } from '../store';
import { Button, Card } from './ui';

interface Movement {
  id: string;
  type: 'IN' | 'OUT' | 'ADJUSTMENT';
  quantity: number;
  quantityAfter: number;
  unit?: string;
  reason?: string;
  createdAt: string;
  actor?: string;
}

export function StockHistory({ product }: { product: Product }) {
  const [rows, setRows] = useState<Movement[]>();
  const [failed, setFailed] = useState(false);
  const [retry, setRetry] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    const signal = controller.signal;
    setRows(undefined);
    setFailed(false);
    apiClient.get<Movement[]>(`/products/${product.id}/history`, { signal })
      .then(({ data }) => { if (!signal.aborted) setRows(data); })
      .catch(() => { if (!signal.aborted) setFailed(true); });
    return () => controller.abort();
  }, [product, retry]);

  return (
    <Card padding="md">
      <h3 className="mb-3 text-sm font-semibold">Stock history</h3>
      {failed ? (
        <div role="alert">Could not load stock movements. <Button size="sm" onClick={() => setRetry(n => n + 1)}>Retry</Button></div>
      ) : !rows ? <p role="status">Loading movements…</p> :
        rows.length === 0 ? <p>No stock movements yet</p> :
        rows.map(row => (
          <div key={row.id} className="flex items-center justify-between gap-3 border-t border-slate-200 py-3 text-sm">
            <div>
              <p>{row.reason || row.type}</p>
              <p className="text-xs opacity-75">{new Date(row.createdAt).toLocaleString('en-IN')} · {row.actor || 'Actor not recorded'}</p>
            </div>
            <div className="text-right">
              <p className="font-semibold">{row.type === 'OUT' ? '−' : row.type === 'IN' ? '+' : ''}{row.quantity} {row.unit}</p>
              <p className="text-xs">After {row.quantityAfter} {row.unit}</p>
            </div>
          </div>
        ))}
    </Card>
  );
}

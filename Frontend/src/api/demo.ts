import type { AxiosAdapter } from 'axios';

// A preview is scoped to this tab. No demo credentials or server-side shop.
export const demoUser = {
  id: 'preview', shopId: 'preview', fullName: 'Lakshmi Rao',
  email: 'preview@example.invalid', shopName: 'Lakshmi Kirana',
};

let active = false;
export function setDemo(value: boolean) { active = value; }
export function isDemo() { return active; }

export const sampleData: AxiosAdapter = async config => {
  if (config.method !== 'get') {
    throw new Error('This demo is read-only. Register your shop to save changes.');
  }
  const createdAt = new Date().toISOString();
  const products = [
    { id: 'rice', name: 'Rice', price: 65, quantity: 24, unit: 'kg' },
    { id: 'oil', name: 'Sunflower Oil', price: 145, quantity: 2, unit: 'L' },
    { id: 'sugar', name: 'Sugar', price: 45, quantity: 12, unit: 'kg' },
  ].map(p => ({ ...p, category: 'Groceries', minStock: 5, createdAt,
    status: p.quantity < 5 ? 'LOW_STOCK' : 'AVAILABLE' }));
  const customer = { id: 'buyer', name: 'Suresh', balance: 30, creditLimit: 1000,
    transactions: [{ id: 'credit', type: 'CREDIT', amount: 30, balanceAfter: 30, createdAt }] };
  const sale = { id: 'sample01', customerId: customer.id, customerName: customer.name,
    shopId: demoUser.shopId, totalAmount: 130, receivedAmount: 100, outstandingAmount: 30,
    paymentMode: 'CASH', status: 'PARTIAL', createdAt,
    items: [{ id: 'line', productId: 'rice', productName: 'Rice', quantity: 2,
      unit: 'kg', unitPrice: 65, totalPrice: 130 }] };
  const routes: Record<string, unknown> = {
    '/products': products, '/products/low-stock': [products[1]],
    '/customers': [customer], '/customers/buyer': customer,
    '/sales': [sale], '/sales/sample01': sale, '/payments': [],
    '/sales/summary': { totalSales: 130, transactionCount: 1 },
  };
  return { config, data: routes[config.url ?? ''] ?? [], status: 200, statusText: 'OK', headers: {} };
};

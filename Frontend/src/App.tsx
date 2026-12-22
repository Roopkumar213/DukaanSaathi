import { Storefront } from './components/Storefront';
import { useState, useEffect, lazy, Suspense } from 'react';
import { useNavigate, useLocation } from 'react-router-dom';
import Landing from './pages/Landing';
import { MobileNav } from './components/Navigation';
import { PanelLeft } from 'lucide-react';
import { LanguageSelector } from './components/ui';
import { Theme } from './components/Brand';
const Reports = lazy(() => import('./pages/Reports'));

import { AuthProvider, useAuth } from './context/AuthContext';
import { AppProvider, useApp } from './store';
import Sidebar from './components/Sidebar';
import Header from './components/Header';
import ToastContainer from './components/Toast';
import SearchOverlay from './components/SearchOverlay';
const Dashboard = lazy(() => import('./pages/Dashboard'));
const Sales = lazy(() => import('./pages/Sales'));
const SaleDetail = lazy(() => import('./pages/SaleDetail'));
const Inventory = lazy(() => import('./pages/Inventory'));
const ProductDetail = lazy(() =>
  import('./pages/Inventory').then((m) => ({ default: m.ProductDetail })),
);
const AddProduct = lazy(() => import('./pages/Inventory').then((m) => ({ default: m.AddProduct })));
const Khata = lazy(() => import('./pages/Khata'));
const CustomerDetail = lazy(() => import('./pages/Khata').then((m) => ({ default: m.CustomerDetail })));
const Payments = lazy(() => import('./pages/Payments'));
const AIAssistant = lazy(() => import('./pages/AIAssistant'));
const Activity = lazy(() => import('./pages/Activity'));
const Settings = lazy(() => import('./pages/Settings'));
import Login from './pages/Login';
const Register = lazy(() => import('./pages/Register'));
const TermsOfService = lazy(() => import('./pages/TermsOfService'));
const PrivacyPolicy = lazy(() => import('./pages/PrivacyPolicy'));
import { BrowserRouter, Routes, Route } from 'react-router-dom';

function AppContent() {
  const { page, dataError, refreshData, loadingData } = useApp();
  const [hidden, toggle] = useState(false);

  useEffect(() => {
    const media = matchMedia('(max-width:767px)');
    const restore = () => {
      if (media.matches) toggle(false);
    };
    media.addEventListener('change', restore);
    return () => media.removeEventListener('change', restore);
  }, []);
  const pages: Record<string, React.ReactNode> = {
    reports: <Reports />,
    overview: <Dashboard />,
    sales: <Sales />,
    'sale-detail': <SaleDetail />,
    inventory: <Inventory />,
    'product-detail': <ProductDetail />,
    'add-product': <AddProduct />,
    khata: <Khata />,
    'customer-detail': <CustomerDetail />,
    payments: <Payments />,
    'ai-assistant': <AIAssistant />,
    activity: <Activity />,
    settings: <Settings />,
    'terms-of-service': <TermsOfService />,
    'privacy-policy': <PrivacyPolicy />,
  };

  return (
    <div className="flex h-dvh overflow-hidden bg-[#F6F7F9]">
      {!hidden && <Sidebar />}
      <div className="flex-1 flex flex-col overflow-hidden">
        <div className="topbar">
          <button
            className="hidden md:block px-4"
            aria-expanded={!hidden}
            aria-label="Toggle sidebar"
            onClick={() => toggle(!hidden)}
          >
            <PanelLeft size={19} />
          </button>
          <Header />
        </div>
        {dataError && (
          <div role="alert" className="p-3 bg-red-100 text-red-900">
            Shop data unavailable or outdated. <button onClick={refreshData}>Retry</button>
          </div>
        )}
        <main key={page} className="workspace flex-1 overflow-y-auto">
          {loadingData && <progress className="block w-full h-1" aria-label="Refreshing shop" />}
          <Suspense fallback={<progress aria-label="Loading" />}>
            {pages[page] ?? <Dashboard />}
          </Suspense>
        </main>
        <MobileNav />
      </div>
      <SearchOverlay />
      <ToastContainer />
    </div>
  );
}

function MainRouter() {
  const { isAuthenticated, isLoading } = useAuth();
  const { pathname } = useLocation();
  const go = useNavigate();
  useEffect(() => {
    window.scrollTo(0, 0);
  }, [pathname]);
  useEffect(() => {
    if (isAuthenticated && pathname !== '/') go('/', { replace: true });
  }, [isAuthenticated, pathname, go]);

  if (isLoading) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-[#F7F8FA]">
        <div className="flex flex-col items-center gap-3">
          <div className="w-10 h-10 border-3 border-[#99502D] border-t-transparent rounded-full animate-spin" />
          <p className="text-sm font-medium text-[#6B7280]">Loading DukaanSaathi...</p>
        </div>
      </div>
    );
  }

  if (!isAuthenticated) {
    if (!['/login', '/register'].includes(pathname)) return <Landing />;
    return (
      <Storefront>
        <div className="auth-tools">
          <button onClick={() => go('/')}>← Home</button>
          <LanguageSelector compact />
          <Theme />
        </div>
        <div className="access-wrap">
          {pathname === '/register' ? (
            <Register onSwitchToLogin={() => go('/login')} />
          ) : (
            <Login onSwitchToRegister={() => go('/register')} />
          )}
        </div>
      </Storefront>
    );
  }

  return (
    <AppProvider>
      <AppContent />
    </AppProvider>
  );
}

export default function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <Suspense fallback={<progress aria-label="Loading" className="w-full" />}>
          <Routes>
            <Route path="/terms-of-service" element={<TermsOfService />} />
            <Route path="/privacy-policy" element={<PrivacyPolicy />} />
            <Route path="*" element={<MainRouter />} />
          </Routes>
        </Suspense>
      </AuthProvider>
    </BrowserRouter>
  );
}

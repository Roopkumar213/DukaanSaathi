import { lazy, Suspense } from "react";
import { useApp } from "./store";
import { MobileNav } from "./components/MobileNav";
import Sidebar from "./components/Sidebar";
import Header from "./components/Header";
import ToastContainer from "./components/Toast";
import SearchOverlay from "./components/SearchOverlay";
const Dashboard = lazy(() => import("./pages/Dashboard"));
const Reports = lazy(() => import("./pages/Reports"));
const Sales = lazy(() => import("./pages/Sales"));
const SaleDetail = lazy(() => import("./pages/SaleDetail"));
const Inventory = lazy(() => import("./pages/Inventory"));
const ProductDetail = lazy(() =>
  import("./pages/Inventory").then((m) => ({ default: m.ProductDetail })),
);
const AddProduct = lazy(() =>
  import("./pages/Inventory").then((m) => ({ default: m.AddProduct })),
);
const Khata = lazy(() => import("./pages/Khata"));
const CustomerDetail = lazy(() =>
  import("./pages/Khata").then((m) => ({ default: m.CustomerDetail })),
);
const Payments = lazy(() => import("./pages/Payments"));
const AIAssistant = lazy(() => import("./pages/AIAssistant"));
const Activity = lazy(() => import("./pages/Activity"));
const Settings = lazy(() => import("./pages/Settings"));
import TermsOfService from "./pages/TermsOfService";
import PrivacyPolicy from "./pages/PrivacyPolicy";
export default function AppContent() {
  const { page } = useApp();

  const pages: Record<string, React.ReactNode> = {
    overview: <Dashboard />,
    reports: <Reports />,
    sales: <Sales />,
    "sale-detail": <SaleDetail />,
    inventory: <Inventory />,
    "product-detail": <ProductDetail />,
    "add-product": <AddProduct />,
    khata: <Khata />,
    "customer-detail": <CustomerDetail />,
    payments: <Payments />,
    "ai-assistant": <AIAssistant />,
    activity: <Activity />,
    settings: <Settings />,
    "terms-of-service": <TermsOfService />,
    "privacy-policy": <PrivacyPolicy />,
  };

  return (
    <div className="flex h-screen overflow-hidden bg-[#F8F9FA]">
      <Sidebar />
      <div className="flex-1 flex flex-col overflow-hidden">
        <Header />
        <main key={page} data-page={page} className="workspace flex-1 overflow-y-auto">
          <Suspense fallback={<div role="status" className="page-skeleton">Loading...</div>}>{pages[page] ?? <Dashboard />}</Suspense>
        </main>
      </div>
      <MobileNav />
      <SearchOverlay />
      <ToastContainer />
    </div>
  );
}

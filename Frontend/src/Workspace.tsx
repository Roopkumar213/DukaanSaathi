import { useWake } from "./hooks/useWake";
import { lazy, Suspense, useEffect } from "react";
import { App as NativeApp } from "@capacitor/app";
import { useAuth } from "./context/AuthContext";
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
  const wake=useWake();
  const { demo, logout } = useAuth();
  const { page, navigate, dataError, loadingData, refreshData } = useApp();

  useEffect(() => {
    if (page === "sales" || page === "activity") void refreshData();
  }, [page, refreshData]);

  useEffect(() => {
    if (!document.documentElement.classList.contains("native")) return;
    const listener = NativeApp.addListener("backButton", () => {
      if (document.querySelector('[role="dialog"],dialog[open]')) {
        document.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", bubbles: true }));
      } else if (page === "overview") void NativeApp.minimizeApp();
      else if (page === "sale-detail") navigate("sales");
      else if (page === "product-detail" || page === "add-product") navigate("inventory");
      else if (page === "customer-detail") navigate("khata");
      else navigate("overview");
    });
    return () => { void listener.then(handle => handle.remove()); };
  }, [page, navigate]);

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
    "ai-assistant": demo ? (
      <section className="p-6">
        <h2 className="text-xl font-bold">Voice assistant</h2>
        <p className="my-3">Sign in to your own shop to use voice, billing and conversation history.</p>
        <button className="rounded-xl bg-teal-800 p-3 text-white" onClick={logout}>Exit demo</button>
      </section>
    ) : <AIAssistant assistantName={wake.profile?.name} />,
    activity: <Activity />,
    settings: <Settings wake={wake} />,
    "terms-of-service": <TermsOfService onBack={()=>navigate("settings")} />,
    "privacy-policy": <PrivacyPolicy onBack={()=>navigate("settings")} />,
  };

  return (
    <div className="shop-shell flex h-screen overflow-hidden bg-[#F8F9FA]">
      <Sidebar />
      <div className="flex-1 flex flex-col overflow-hidden">
        <Header />
        {wake.listening && !wake.training && <div className="flex items-center justify-center gap-3 bg-teal-950 text-white px-2 text-xs">
          <span className="truncate">Mic on · Listening for “{wake.profile?.name}”</span>
          <button type="button" className="shrink-0 py-2 font-semibold underline" onClick={()=>wake.enable(false)}>Turn off</button>
        </div>}
        {demo && <div className="flex items-center justify-between bg-amber-100 px-4 py-2 text-sm text-amber-950">
          <span>Demo shop · Read only</span>
          <button className="font-bold underline p-2" onClick={logout}>Exit demo</button>
        </div>}
        <main key={page} data-page={page} className="workspace flex-1 overflow-y-auto">
          {dataError && (
            <div role="alert" className="p-3 text-sm bg-amber-50 text-amber-900">
              Some shop records could not refresh. Check the latest sales before entering a bill again.
              <button className="ml-2 underline" disabled={loadingData} onClick={() => void refreshData()}>
                {loadingData ? "Refreshing..." : "Retry"}
              </button>
            </div>
          )}
          <Suspense fallback={<div role="status" className="page-skeleton">Loading...</div>}>{pages[page] ?? <Dashboard />}</Suspense>
        </main>
      </div>
      <MobileNav />
      <SearchOverlay />
      <ToastContainer />
    </div>
  );
}

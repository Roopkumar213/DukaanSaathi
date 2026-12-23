import { Storefront } from "./components/Storefront";
import { lazy, Suspense } from "react";
import { useLocation, useNavigate } from "react-router-dom";
import Landing from "./pages/Studio";

import { AuthProvider, useAuth } from "./context/AuthContext";
const MerchantWorkspace = lazy(() => import("./MerchantWorkspace"));
const Login = lazy(() => import("./pages/Login"));
const Register = lazy(() => import("./pages/Register"));
import TermsOfService from "./pages/TermsOfService";
import PrivacyPolicy from "./pages/PrivacyPolicy";
import { BrowserRouter, Routes, Route } from "react-router-dom";

function MainRouter() {
  const { isAuthenticated, isLoading } = useAuth();
  const { pathname } = useLocation();
  const navigate = useNavigate();

  if (isLoading) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-[#F7F8FA]">
        <div className="flex flex-col items-center gap-3">
          <div className="w-10 h-10 border-3 border-[#4338CA] border-t-transparent rounded-full animate-spin" />
          <p className="text-sm font-medium text-[#6B7280]">
            Loading DukaanSaathi...
          </p>
        </div>
      </div>
    );
  }

  if (!isAuthenticated) {
    if (!["/login", "/register"].includes(pathname)) return <Landing />;
    return (
      <Storefront>
        {pathname === "/register" ? (
          <Register onSwitchToLogin={() => navigate("/login")} />
        ) : (
          <Login onSwitchToRegister={() => navigate("/register")} />
        )}
      </Storefront>
    );
  }

  return <MerchantWorkspace />;
}

export default function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <Suspense
          fallback={
            <div role="status" className="route-loader">
              Loading DukaanSaathi...
            </div>
          }
        >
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

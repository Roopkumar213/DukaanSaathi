import { ShopMark } from "./components/ShopMark";
import { Storefront } from "./components/Storefront";
import { lazy, Suspense } from "react";
import { Navigate, useLocation, useNavigate } from "react-router-dom";
const Landing = lazy(() => import("./pages/Studio"));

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
          <ShopMark />
          <p className="text-sm font-medium text-[#6B7280]">
            Loading DukaanSaathi...
          </p>
        </div>
      </div>
    );
  }

  if (!isAuthenticated) {
    if (!["/login", "/register"].includes(pathname)) {
      return document.documentElement.classList.contains("native") ? <Navigate to="/login" replace /> : <Landing />;
    }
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
              <ShopMark />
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

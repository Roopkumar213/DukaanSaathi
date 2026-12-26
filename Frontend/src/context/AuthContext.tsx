import axios from 'axios';
import { API_BASE_URL } from '../api/client';
import { demoUser, setDemo } from '../api/demo';
import { createContext, useContext, useState, useEffect, ReactNode } from 'react';
import { authApi, AuthResponse, UserDto, LoginPayload, RegisterPayload } from '../api/authApi';

interface AuthContextType {
  token: string | null;
  user: UserDto | null;
  isAuthenticated: boolean;
  isLoading: boolean;
  login: (data: LoginPayload) => Promise<void>;
  register: (data: RegisterPayload) => Promise<void>;
  demo: boolean;
  preview: () => void;
  logout: () => void;
}

const AuthContext = createContext<AuthContextType | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setToken] = useState<string | null>(localStorage.getItem('dukaanai_token'));
  const [user, setUser] = useState<UserDto | null>(() => {
    const saved = localStorage.getItem('dukaanai_user');
    return saved ? JSON.parse(saved) : null;
  });
  const [isLoading, setIsLoading] = useState<boolean>(true);

  const [demo, setPreview] = useState(false);
  const [unavailable, setUnavailable] = useState(false);
  const [attempt, retry] = useState(0);

  useEffect(() => {
    let cancelled = false;
    const saved = localStorage.getItem('dukaanai_token');
    if (!saved) {
      setIsLoading(false);
      // Start waking a sleeping instance while the visitor fills out the form.
      if (import.meta.env.PROD) void axios.get(API_BASE_URL + '/health', {timeout: 120000}).catch(() => {});
      return;
    }
    authApi.getMe().then(me => {
      if (cancelled) return;
      setUser(me);
      localStorage.setItem('dukaanai_user', JSON.stringify(me));
    }).catch(error => {
      if (cancelled) return;
      if ([401, 403].includes(error.response?.status)) {
        setToken(null);
        setUser(null);
        localStorage.removeItem('dukaanai_token');
        localStorage.removeItem('dukaanai_user');
      } else setUnavailable(true);
    }).finally(() => { if (!cancelled) setIsLoading(false); });
    return () => { cancelled = true; };
  }, [attempt]);

  const preview = () => {
    setDemo(true);
    setPreview(true);
    setUser(demoUser);
  };

  const handleAuthSuccess = (res: AuthResponse) => {
    setToken(res.token);
    const userDto: UserDto = {
      id: res.userId,
      email: res.email,
      fullName: res.fullName,
      shopId: res.shopId,
      shopName: res.shopName,
    };
    setUser(userDto);
    localStorage.setItem('dukaanai_token', res.token);
    localStorage.setItem('dukaanai_user', JSON.stringify(userDto));
  };

  const login = async (data: LoginPayload) => {
    const res = await authApi.login(data);
    handleAuthSuccess(res);
  };

  const register = async (data: RegisterPayload) => {
    const res = await authApi.register(data);
    handleAuthSuccess(res);
  };

  const logout = () => {
    setDemo(false);
    setPreview(false);
    setUnavailable(false);
    setToken(null);
    setUser(null);
    localStorage.removeItem('dukaanai_token');
    localStorage.removeItem('dukaanai_user');
  };

  if (unavailable) return (
    <main className="min-h-screen grid place-content-center gap-4 p-6 text-center">
      <h1>Could not reach your shop</h1>
      <p>Your session is saved. Check your connection and try again.</p>
      <button className="rounded-xl bg-teal-800 p-3 text-white" onClick={() => {
        setUnavailable(false); setIsLoading(true); retry(n => n + 1);
      }}>Retry connection</button>
      <button onClick={logout}>Sign out</button>
    </main>
  );

  return (
    <AuthContext.Provider value={{ token, user, demo, preview, isAuthenticated: demo || !!token, isLoading, login, register, logout }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used within AuthProvider');
  return ctx;
}

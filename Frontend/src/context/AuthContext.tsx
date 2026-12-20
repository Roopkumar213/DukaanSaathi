import { createContext, useContext, useState, useEffect, ReactNode } from 'react';
import i18n from '../i18n/i18n';
import { SettingsPayload, authApi, AuthResponse, UserDto, LoginPayload, RegisterPayload } from '../api/authApi';

interface AuthContextType {
  token: string | null;
  user: UserDto | null;
  isAuthenticated: boolean;
  isLoading: boolean;
  login: (data: LoginPayload) => Promise<void>;
  register: (data: RegisterPayload) => Promise<void>;
  saveSettings: (data: SettingsPayload) => Promise<void>;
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

  useEffect(() => {
    let active = true;
    async function checkAuth() {
      if (token) {
        try {
          const me = await authApi.getMe();
          if (!active) return;
          if (me.language) void i18n.changeLanguage(me.language);
          setUser(me);
          localStorage.setItem('dukaanai_user', JSON.stringify(me));
        } catch (e) {
          if (!active) return;
          console.error('Session expired or invalid token', e);
          setToken(null);
          setUser(null);
          localStorage.removeItem('dukaanai_token');
          localStorage.removeItem('dukaanai_user');
        }
      }
      setIsLoading(false);
    }
    checkAuth();
    return () => { active = false; };
  }, [token]);

  const handleAuthSuccess = (res: AuthResponse) => {
    setIsLoading(true);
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

  const saveSettings = async (data: SettingsPayload) => {
    const updated = await authApi.updateSettings(data);
    if (token !== localStorage.getItem('dukaanai_token')) return;
    localStorage.setItem('dukaanai_user', JSON.stringify(updated));
    setUser(updated);
    if (updated.language) void i18n.changeLanguage(updated.language);
  };

  const logout = () => {
    setToken(null);
    setUser(null);
    localStorage.removeItem('dukaanai_token');
    localStorage.removeItem('dukaanai_user');
  };

  return (
    <AuthContext.Provider value={{ token, user, isAuthenticated: !!token, isLoading, login, register, saveSettings, logout }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used within AuthProvider');
  return ctx;
}

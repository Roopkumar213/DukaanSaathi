import React, { useState } from 'react';
import { useAuth } from '../context/AuthContext';
import { Button, Input } from '../components/ui';
import { Link } from 'react-router-dom';

interface LoginProps {
  onSwitchToRegister: () => void;
}

export default function Login({ onSwitchToRegister }: LoginProps) {
  const { login } = useAuth();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!email.trim() || !password) {
      setError('Please enter both email and password.');
      return;
    }
    setError(null);
    setLoading(true);
    try {
      await login({ email: email.trim(), password });
    } catch (err: any) {
      setError(err.response?.data?.message || 'Invalid email or password.');
    } finally {
      setLoading(false);
    }
  };

  const handleFillDemo = () => {
    setEmail('demo@dukaan.ai');
    setPassword('password123');
    setError(null);
  };

  return (
    <div className="shop-entry">
      <div className="shop-window" aria-hidden="true"><img src="/kirana.svg" alt="" /></div>
      <div className="w-full max-w-[400px] bg-white rounded-[16px] border border-[#DFE3DA] p-8 flex flex-col gap-6">
        {/* Brand header */}
        <div className="flex flex-col items-center text-center">
          <div className="w-10 h-10 rounded-[11px] bg-[#12634F] flex items-center justify-center text-white font-bold text-sm mb-3">
            DukaanSaathi
          </div>
          <h1>Welcome back</h1>
          <p>Sign in to your shop.</p>
        </div>

        {error && (
          <div className="p-3 bg-[#FEE2E2] border border-[#FCA5A5] rounded-[11px] text-xs text-[#DC2626]">
            {error}
          </div>
        )}

        <form onSubmit={handleSubmit} className="flex flex-col gap-4">
          <Input
            label="Email Address"
            type="email"
            placeholder="merchant@example.com"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            required
          />

          <Input
            label="Password"
            type="password"
            placeholder="••••••••"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            required
          />

          <div className="flex flex-col gap-2 pt-1">
            <Button type="submit" size="md" variant="primary" loading={loading} className="w-full">
              Sign In
            </Button>
            <button
              type="button"
              onClick={handleFillDemo}
              className="w-full py-2.5 px-4 text-xs font-semibold text-[#12634F] bg-[#E5F3EA] border border-[#ACD3BE] rounded-[11px] hover:bg-[#CDE9D9] transition-colors cursor-pointer flex items-center justify-center gap-1.5"
            >
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                <path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" />
                <circle cx="9" cy="7" r="4" />
                <polyline points="16 11 18 13 22 9" />
              </svg>
              Fill Demo Details (Testing)
            </button>
          </div>
        </form>

        {/* Footer */}
        <div className="text-center text-xs text-[#596E65] border-t border-[#EDF0E9] pt-4">
          New retailer?{' '}
          <button
            type="button"
            onClick={onSwitchToRegister}
            className="text-[#12634F] font-semibold hover:text-[#094936] hover:underline cursor-pointer"
          >
            Register your shop
          </button>
        </div>

        <div className="flex items-center justify-center gap-3 text-[11px] text-[#687C73]">
          <Link to="/terms-of-service" className="hover:text-[#162F29] underline">Terms of Service</Link>
          <span>&bull;</span>
          <Link to="/privacy-policy" className="hover:text-[#162F29] underline">Privacy Policy</Link>
        </div>
      </div>
    </div>
  );
}

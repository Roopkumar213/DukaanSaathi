import { CredentialsField } from '../components/Storefront';
import { ArrowRight, Play } from 'lucide-react';
import React, { useState } from 'react';
import { useAuth } from '../context/AuthContext';
import { Button } from '../components/ui';
import { Link } from 'react-router-dom';

interface LoginProps {
  onSwitchToRegister: () => void;
}

export default function Login({ onSwitchToRegister }: LoginProps) {
  const { login, preview } = useAuth();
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
      setError(!err.response || err.response.status >= 500
        ? 'The server is taking longer than usual. Please try signing in again.'
        : 'Invalid email or password.');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="access sign-in">
      <header><h1>Welcome back</h1><p>Sign in to your DukaanSaathi account.</p></header>

        {error && (
          <div className="p-3 bg-[#FEE2E2] border border-[#FCA5A5] rounded-[8px] text-xs text-[#DC2626]">
            {error}
          </div>
        )}

        {loading && <p role="status">Connecting to your shop… First startup can take a minute.</p>}
        <form onSubmit={handleSubmit} className="flex flex-col gap-4">
          <CredentialsField value={email} update={setEmail}/>
          <CredentialsField password value={password} update={setPassword}/>
          <div className="flex flex-col gap-2 pt-1">
            <Button type="submit" size="md" variant="primary" loading={loading} className="w-full">
              Sign in <ArrowRight size={18}/>
            </Button>
            <button
              type="button"
              disabled={loading} onClick={preview}
              className="w-full py-2.5 px-4 text-xs font-semibold text-[#00786C] bg-[#E7FAF4] border border-[#ACE4D6] rounded-[8px] hover:bg-[#DBEAFE] transition-colors cursor-pointer flex items-center justify-center gap-1.5"
            >
              <Play size={16}/> Explore demo shop
            </button>
          </div>
        </form>

        {/* Footer */}
        <div className="text-center text-xs text-[#64748B] border-t border-[#F1F5F9] pt-4">
          New to DukaanSaathi?{' '}
          <button
            type="button"
            onClick={onSwitchToRegister}
            className="text-[#00786C] font-semibold hover:text-[#005F56] hover:underline cursor-pointer"
          >
            Register your shop
          </button>
        </div>

        <div className="flex items-center justify-center gap-3 text-[11px] text-[#94A3B8]">
          <Link to="/terms-of-service" className="hover:text-[#0F172A] underline">Terms of Service</Link>
          <span>&bull;</span>
          <Link to="/privacy-policy" className="hover:text-[#0F172A] underline">Privacy Policy</Link>
        </div>
    </div>
  );
}

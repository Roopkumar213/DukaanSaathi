import React, { useState } from 'react';
import { useAuth } from '../context/AuthContext';
import { Button, Input } from '../components/ui';
import { Link } from 'react-router-dom';

interface RegisterProps {
  onSwitchToLogin: () => void;
}

export default function Register({ onSwitchToLogin }: RegisterProps) {
  const { register } = useAuth();
  const [fullName, setFullName] = useState('');
  const [shopName, setShopName] = useState('');
  const [email, setEmail] = useState('');
  const [phone, setPhone] = useState('');
  const [password, setPassword] = useState('');
  const [visible,show]=useState(false); const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!fullName.trim() || !shopName.trim() || !email.trim() || !password) {
      setError('Please fill in all required fields.');
      return;
    }
    setError(null);
    setLoading(true);
    try {
      await register({
        fullName: fullName.trim(),
        shopName: shopName.trim(),
        email: email.trim(),
        phone: phone.trim() || undefined,
        password,
      });
    } catch (err: any) {
      setError(err.response?.data?.message || 'Registration failed. Email might already exist.');
    } finally {
      setLoading(false);
    }
  };

  const handleFillDemo = () => {
    setShopName('Lakshmi Kirana & General Store');
    setFullName('Lakshmi Rao');
    setEmail(`tester_${Date.now().toString().slice(-4)}@dukaan.ai`);
    setPhone('9876543210');
    setPassword('password123');
    setError(null);
  };

  return (
    <div className="shop-entry">
      <div className="shop-window" aria-hidden="true"><img src="/kirana.svg" alt="" /></div>
      <div className="w-full max-w-[440px] bg-white rounded-[16px] border border-[#E2E5E9] p-8 flex flex-col gap-5">
        {/* Brand header */}
        <div className="flex flex-col items-center text-center">
          <div className="w-10 h-10 rounded-[11px] bg-[#273440] flex items-center justify-center text-white font-bold text-sm mb-2.5">
            DukaanSaathi
          </div>
          <h1>Set up your shop</h1>
          <p>Create your account to start billing and tracking stock.</p>
        </div>

        {error && (
          <div role="alert" className="p-3 bg-[#FEE2E2] border border-[#FCA5A5] rounded-[11px] text-xs text-[#DC2626]">
            {error}
          </div>
        )}

        <form onSubmit={handleSubmit} className="flex flex-col gap-3.5">
          <Input
            label="Shop / Store Name *"
            placeholder="e.g. Balaji Provision Store"
            value={shopName}
            onChange={(e) => setShopName(e.target.value)}
            required
          />

          <Input
            label="Merchant Full Name *"
            placeholder="e.g. Suresh Patel"
            value={fullName}
            onChange={(e) => setFullName(e.target.value)}
            required
          />

          <div className="grid grid-cols-2 gap-3">
            <Input
              label="Email Address *"
              type="email"
              placeholder="suresh@example.com"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              required
            />

            <Input
              label="Phone (Optional)"
              placeholder="9876543210"
              value={phone}
              onChange={(e) => setPhone(e.target.value)}
            />
          </div>

          <Input
            label="Password *"
            type={visible?"text":"password"} autoComplete="new-password" minLength={6}
            placeholder="Minimum 6 characters"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            required
          />

<label><input type="checkbox" checked={visible} onChange={e=>show(e.target.checked)}/> Show password</label><div className="flex flex-col gap-2 pt-1">
            <Button type="submit" size="md" variant="primary" loading={loading} className="w-full">
              Create Store &amp; Start
            </Button>
            <button
              type="button"
              onClick={handleFillDemo}
              className="w-full py-2.5 px-4 text-xs font-semibold text-[#273440] bg-[#EFF3F6] border border-[#D4DCE3] rounded-[11px] hover:bg-[#E4E9EF] transition-colors cursor-pointer flex items-center justify-center gap-1.5"
            >
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                <path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" />
                <circle cx="9" cy="7" r="4" />
                <polyline points="16 11 18 13 22 9" />
              </svg>
              Fill demo details
            </button>
          </div>
        </form>

        {/* Footer */}
        <div className="text-center text-xs text-[#586270] border-t border-[#F2F4F6] pt-3">
          Already registered?{' '}
          <button
            type="button"
            onClick={onSwitchToLogin}
            className="text-[#273440] font-semibold hover:text-[#151C23] hover:underline cursor-pointer"
          >
            Sign in to existing store
          </button>
        </div>

        <div className="flex items-center justify-center gap-3 text-[11px] text-[#646F7C]">
          <Link to="/terms-of-service" className="hover:text-[#1C222B] underline">Terms of Service</Link>
          <span>&bull;</span>
          <Link to="/privacy-policy" className="hover:text-[#1C222B] underline">Privacy Policy</Link>
        </div>
    </div>
            </div>
  );
}

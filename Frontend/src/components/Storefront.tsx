import { useState, type ReactNode } from "react";
import {
  Rotate3D,
  Store,
  Mic,
  Eye,
  EyeOff,
  LockKeyhole,
  Mail,
} from "lucide-react";
import { Input } from "./ui";

import { Brand, ThemeSwitcher } from "./Aurora";
import CounterView from "./CounterView";
import { Link } from "react-router-dom";
export function Storefront({ children }: { children: ReactNode }) {
  return (
    <div className="portal">
      <section className="auth-art">
        <Link to="/">
          <Brand />
        </Link>
        <div className="auth-illustration">
          <CounterView model="market-basket" />
        </div>
        <h2>Your shop, just talk.</h2>
      </section>
      <main>
        <div className="auth-theme">
          <ThemeSwitcher />
        </div>
        {children}
      </main>
    </div>
  );
}
export function CredentialsField({
  password = false,
  value,
  update,
}: {
  password?: boolean;
  value: string;
  update: (s: string) => void;
}) {
  const [visible, setVisible] = useState(false);
  const Icon = password ? LockKeyhole : Mail;
  return (
    <div className="credential">
      <Input
        label={password ? "Password" : "Email address"}
        type={password ? (visible ? "text" : "password") : "email"}
        autoComplete={password ? "current-password" : "username"}
        placeholder={password ? "Enter your password" : "you@example.com"}
        value={value}
        onChange={(e) => update(e.target.value)}
        required
      />
      <Icon size={19} />
      {password && (
        <button
          type="button"
          aria-label={visible ? "Hide password" : "Show password"}
          onClick={() => setVisible(!visible)}
        >
          {visible ? <EyeOff size={19} /> : <Eye size={19} />}
        </button>
      )}
    </div>
  );
}

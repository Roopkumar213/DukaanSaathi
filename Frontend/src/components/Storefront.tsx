import Turntable from '../components/Turntable';
import { useState, type ReactNode } from 'react';
import { Store, Mic, Eye, EyeOff, LockKeyhole, Mail } from 'lucide-react';
import { Input } from './ui';

const slides = [
  ['Your shop, just talk.', 'Manage sales, stock and khata with your voice.'],
  ['Every sale in sync.', 'Create bills and track payments in one place.'],
  ['Stay ahead of stock.', 'See what’s running low before you run out.'],
];

export function Storefront({ children }: { children: ReactNode }) {
  const [slide, setSlide] = useState(0);

  return (
    <div className="portal">
      <section className="showcase">
        <div className="wordmark">
          <span>
            <Store size={26} />
          </span>
          Dukaan<b>Saathi</b>
        </div>
        <div className="model">
          <Turntable />
          <div aria-hidden="true" className="coin">
            {Array.from({ length: 9 }, (_, i) => (
              <i key={i} style={{ transform: 'translateZ(' + i + 'px)' }}>
                {i === 8 && '₹'}
              </i>
            ))}
          </div>
          <div className="voice">
            <Mic size="56%" strokeWidth={2.5} />
          </div>
          <span aria-hidden="true" className="glint">
            ✦
          </span>
          <span aria-hidden="true" className="glint">
            ✦
          </span>
        </div>
        <div className="pitch">
          <div key={slide} aria-live="polite">
            <h2>{slides[slide][0]}</h2>
            <p>{slides[slide][1]}</p>
          </div>
          <div>
            {slides.map(([title], i) => (
              <button
                key={title}
                aria-label={title}
                aria-pressed={i === slide}
                onClick={() => setSlide(i)}
              />
            ))}
          </div>
        </div>
      </section>
      <main>{children}</main>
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
        label={password ? 'Password' : 'Email address'}
        type={password ? (visible ? 'text' : 'password') : 'email'}
        autoComplete={password ? 'current-password' : 'username'}
        placeholder={password ? 'Enter your password' : 'you@example.com'}
        value={value}
        onChange={(e) => update(e.target.value)}
        required
      />
      <Icon size={19} />
      {password && (
        <button
          type="button"
          aria-label={visible ? 'Hide password' : 'Show password'}
          onClick={() => setVisible(!visible)}
        >
          {visible ? <EyeOff size={19} /> : <Eye size={19} />}
        </button>
      )}
    </div>
  );
}

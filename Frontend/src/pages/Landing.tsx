import Turntable from '../components/Turntable';
import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  ArrowRight,
  CirclePlay,
  AudioLines,
  ReceiptText,
  Package,
  BookOpen,
  Wallet,
} from 'lucide-react';
import { Brand, Theme } from '../components/Brand';
import { SUPPORTED_LANGUAGES } from '../i18n/i18n';
const modules = [
  [
    'Billing',
    'basket',
    'Build a bill from your shelves',
    'Pick products, check quantities and review the total before saving.',
    'Add rice to my bill',
    ReceiptText,
  ],
  [
    'Inventory',
    'stock',
    'Know what needs restocking',
    'Review low stock or scan a supplier list and correct each line before import.',
    'How much rice is left?',
    Package,
  ],
  [
    'Khata',
    'ledger',
    'Keep credit clear',
    'See who owes you money and record repayments against each customer.',
    'Who owes me money?',
    BookOpen,
  ],
  [
    'Payments',
    'terminal',
    'Follow your collections',
    'Review cash and UPI entries. A manual entry alone does not verify a transfer.',
    'How much did I sell today?',
    Wallet,
  ],
] as const;
export default function Landing() {
  const scene = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const observer = new IntersectionObserver(([entry]) => {
      scene.current?.classList.toggle('paused', !entry.isIntersecting);
    });
    if (scene.current) observer.observe(scene.current);
    return () => observer.disconnect();
  }, []);
  const [tab, set] = useState(0);

  const [, model, title, description, example] = modules[tab];
  return (
    <div className="site">
      <header>
        <Brand />
        <nav>
          <a href="#tour">Product tour</a>
          <a href="#steps">How it works</a>
          <a href="#faq">FAQ</a>
        </nav>
        <div>
          <Theme />
          <Link to="/login">Sign in</Link>
          <Link className="cta" to="/register">
            Get started <ArrowRight />
          </Link>
        </div>
      </header>
      <main>
        <section className="hero">
          <div>
            <a className="pill" href="#languages">
              <AudioLines /> Voice AI in {SUPPORTED_LANGUAGES.length} languages
            </a>
            <h1>
              Your Shop.
              <br />
              <em>Your Voice.</em>
              <br />
              Your Business.
            </h1>
            <p>
              Manage billing, inventory, Khata and payments effortlessly with your multilingual AI
              business assistant.
            </p>
            <div className="actions">
              <Link className="cta" to="/register">
                Get started <ArrowRight />
              </Link>
              <a href="#tour" className="outline">
                <CirclePlay /> Explore demo
              </a>
            </div>
          </div>
          <div
            ref={scene}
            className="diorama"
            onPointerMove={(e) => {
              if (e.pointerType === 'mouse')
                e.currentTarget.style.setProperty(
                  '--tilt',
                  ((e.nativeEvent.clientX - e.currentTarget.getBoundingClientRect().left) /
                    e.currentTarget.clientWidth -
                    0.5) *
                    8 +
                    'deg',
                );
            }}
            onPointerLeave={(e) => e.currentTarget.style.removeProperty('--tilt')}
          >
            <Turntable />
            <a className="token" href="#tour" onClick={() => set(0)}>
              <img src="/terminal.webp" alt="" />
              Billing
            </a>
            <a className="token" href="#tour" onClick={() => set(1)}>
              <img src="/stock.webp" alt="" />
              Inventory
            </a>
            <a className="sonic" href="#tour" aria-label="Voice examples">
              <i className="orb" />
              <AudioLines />
            </a>
          </div>
        </section>
        <section id="tour">
          <h2>One assistant for your whole shop.</h2>
          <div className="choices">
            {modules.map(([label, , , , , Icon], i) => (
              <button key={label} aria-pressed={i === tab} onClick={() => set(i)}>
                <Icon />
                {label}
              </button>
            ))}
          </div>
          <article key={tab} aria-live="polite">
            <img loading="lazy" width="330" height="330" src={'/' + model + '.webp'} alt="" />
            <div>
              <h3>{title}</h3>
              <p>{description}</p>
              <small>Example voice request</small>
              <blockquote>
                <AudioLines /> “{example}”
              </blockquote>
              <Link to="/login">Try in your shop →</Link>
            </div>
          </article>
        </section>
        <section id="steps">
          <h2>From voice to bill</h2>
          <div>
            {[
              'Register your shop and choose your language.',
              'Add products or scan a stock list.',
              'Speak a sale, check the details and confirm.',
            ].map((s, i) => (
              <div key={s}>
                <b>0{i + 1}</b>
                <p>{s}</p>
              </div>
            ))}
          </div>
        </section>
        <section id="languages">
          <h2>Speak your language</h2>
          {SUPPORTED_LANGUAGES.map((l) => (
            <span lang={l.code} key={l.code}>
              {l.nativeLabel}
            </span>
          ))}
        </section>
        <section id="faq">
          <h2>Common questions</h2>
          {[
            [
              'Can I use it without a microphone?',
              'Yes. Use manual billing, product search and text commands.',
            ],
            [
              'Does scanning change stock immediately?',
              'No. Check the extracted products, quantities and prices before importing.',
            ],
            [
              'Do I need to use English?',
              'Choose a supported interface language in Settings. Voice availability depends on your configured provider.',
            ],
          ].map(([q, a]) => (
            <details key={q}>
              <summary>{q}</summary>
              <p>{a}</p>
            </details>
          ))}
        </section>
        <section className="final">
          <h2>Ready to open your shop?</h2>
          <Link className="cta" to="/register">
            Get started <ArrowRight />
          </Link>
        </section>
      </main>
      <footer>
        <Brand />
        <Link to="/terms-of-service">Terms of Service</Link>
        <Link to="/privacy-policy">Privacy Policy</Link>
      </footer>
    </div>
  );
}

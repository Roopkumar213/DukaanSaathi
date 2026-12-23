import { useState } from "react";
import { Link } from "react-router-dom";
import {
  ArrowRight,
  AudioLines,
  ScanLine,
  Boxes,
  BookOpen,
  Wallet,
  Rotate3D,
  Play,
} from "lucide-react";
import { LanguageMap } from "../components/LanguageMap";
import { Brand, Scene3D, ThemeSwitcher } from "../components/Aurora";

const workflows = [
  {
    title: "Smart billing",
    icon: ScanLine,
    body: "Say what you sold. Review each item and its price before recording the sale.",
    action: "Review a bill",
    lines: ["Items and quantities", "Shop prices", "Confirm sale"],
  },
  {
    title: "Intelligent inventory",
    icon: Boxes,
    body: "Keep shelf quantities, incoming stock and low-stock alerts together.",
    action: "Explore stock",
    lines: ["Product catalogue", "Stock on hand", "Reorder level"],
  },
  {
    title: "Digital khata",
    icon: BookOpen,
    body: "Open a customer ledger to follow credit sales and repayments.",
    action: "Open ledger",
    lines: ["Customer account", "Credit entries", "Balance due"],
  },
  {
    title: "Instant payments",
    icon: Wallet,
    body: "Follow cash and UPI collections, with verification status visible at a glance.",
    action: "See payment journey",
    lines: [
      "Choose payment method",
      "Review payment details",
      "Check verification status",
    ],
  },
];
const languages = [
  "English",
  "हिन्दी",
  "తెలుగు",
  "தமிழ்",
  "ಕನ್ನಡ",
  "മലയാളം",
  "मराठी",
  "ગુજરાતી",
  "বাংলা",
  "ਪੰਜਾਬੀ",
  "ଓଡ଼ିଆ",
];
export default function Landing() {
  const [feature, setFeature] = useState(0),
    [language, setLanguage] = useState(0),
    [sample, setSample] = useState(false);

  const current = workflows[feature];
  return (
    <main className="landing">
      <header className="land-nav">
        <a href="#top">
          <Brand />
        </a>
        <nav>
          {[
            ["Features", "features"],
            ["How it works", "workflow"],
            ["AI Assistant", "assistant"],
            ["Languages", "languages"],
          ].map(([text, id]) => (
            <a key={id} href={"#" + id}>
              {text}
            </a>
          ))}
        </nav>
        <div>
          <ThemeSwitcher />
          <Link to="/login">Sign In</Link>
          <Link className="small-cta" to="/register">
            Get Started
          </Link>
        </div>
      </header>
      <section id="top" className="land-hero">
        <div className="hero-copy">
          <div className="hero-kicker">
            <AudioLines size={18} /> Voice-first retail assistant
          </div>
          <h1>
            Your Shop.
            <br />
            Your Voice.
            <br />
            <em>Your AI Saathi.</em>
          </h1>
          <p>
            Manage billing, inventory, payments and khata with the power of your
            voice. Built for India's local retailers.
          </p>
          <div className="cta-row">
            <Link className="main-cta" to="/register">
              Get Started Free <ArrowRight size={18} />
            </Link>
            <a className="demo-link" href="#assistant">
              <Play size={15} /> Explore AI Demo
            </a>
          </div>
        </div>
        <div className="hero-art">
          <div className="orbit-grid" />
          <Scene3D />
          <div className="scene-caption">
            <Rotate3D size={16} /> Interactive storefront
          </div>
        </div>
      </section>
      <section id="assistant" className="orb-story">
        <Scene3D orb state={sample ? "PROCESSING" : "IDLE"} />
        <div>
          <small>Illustrative voice demo</small>
          <h2>Meet your AI Saathi.</h2>
          <p>Try a shop question to preview the conversation.</p>
          <button className="demo-link" onClick={() => setSample(!sample)}>
            <AudioLines size={17} /> How much rice is left?
          </button>
          {sample && (
            <p role="status">
              In your shop, Saathi looks up rice in your inventory and reads the
              current quantity.
            </p>
          )}
        </div>
      </section>
      <section id="features" className="story">
        <h2>Inside your shop.</h2>
        <div className="feature-grid">
          {workflows.map(({ title, icon: Icon, body, action }, i) => (
            <article key={title}>
              <Icon />
              <h3>{title}</h3>
              <p>{body}</p>
              <a href="#workflow" onClick={() => setFeature(i)}>
                {action} <ArrowRight size={15} />
              </a>
            </article>
          ))}
        </div>
      </section>
      <section id="workflow" className="workflow story">
        <div>
          <small>Illustrative walkthrough</small>
          <h2>How it works.</h2>
          <select
            aria-label="Workflow"
            value={feature}
            onChange={(e) => setFeature(+e.target.value)}
          >
            {workflows.map((w, i) => (
              <option key={w.title} value={i}>
                {w.title}
              </option>
            ))}
          </select>
        </div>
        <div className="workflow-view">
          <Scene3D workflow={feature} />
          <ol key={feature}>
            {current.lines.map((line) => (
              <li key={line}>{line}</li>
            ))}
          </ol>
        </div>
      </section>
      <section id="languages" className="story language-story">
        <LanguageMap
          active={language}
          names={languages}
          onChange={setLanguage}
        />
        <div>
          <h2>Your shop's language.</h2>
          <div className="language-grid">
            {languages.map((lang, i) => (
              <button
                key={lang}
                aria-pressed={language === i}
                onClick={() => setLanguage(i)}
              >
                {lang}
              </button>
            ))}
          </div>
          <p aria-live="polite">
            {
              [
                "English",
                "Hindi",
                "Telugu",
                "Tamil",
                "Kannada",
                "Malayalam",
                "Marathi",
                "Gujarati",
                "Bengali",
                "Punjabi",
                "Odia",
              ][language]
            }{" "}
            interface available in the shop workspace.
          </p>
        </div>
      </section>
      <section className="story preview-section">
        <div>
          <small>Product preview</small>
          <h2>Step inside DukaanSaathi.</h2>
          <p>
            A new shop opens with an empty ledger. See where your sales, stock alerts and collections appear.
          </p>
          <Link className="demo-link" to="/login">
            Open sign in <ArrowRight size={16} />
          </Link>
        </div>
        <div className="device-preview">
          <a href="/shop-preview.webp" target="_blank" rel="noreferrer" aria-label="Enlarge the illustrative shop dashboard"><img loading="lazy" src="/shop-preview.webp" alt="Actual dashboard of an empty demonstration shop" width="1360" height="830"/></a>
        </div>
      </section>
      <footer className="closing">
        <div className="closing-shop">
          <Scene3D />
        </div>
        <Brand />
        <h2>Open your storefront.</h2>
        <Link className="main-cta" to="/register">
          Get Started Free <ArrowRight size={18} />
        </Link>
      </footer>
    </main>
  );
}

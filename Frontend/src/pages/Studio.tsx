import {
  motion,
  useReducedMotion,
  useScroll,
  useTransform,
} from "motion/react";
import { ArrowUpRight, AudioLines, ArrowDown, ReceiptText } from "lucide-react";
import { useRef, useState } from "react";
import { Link } from "react-router-dom";
import { Brand, ThemeSwitcher } from "../components/Aurora";
import "./studio.css";
import CounterView from "../components/CounterView";

const chapters = [
  [
    "Voice billing",
    "“Two milks and one bread.”",
    "Milk 2 × ₹30  +  Bread ₹30",
    "Review bill · ₹90",
  ],
  [
    "Inventory",
    "One less bag of rice.",
    "Rice · 5 kg bags · 4 → 3",
    "Below reorder level of 4",
  ],
  [
    "Khata",
    "“How much does Ramesh owe?”",
    "Credit ₹500 · Repaid ₹200",
    "Balance ₹300",
  ],
  [
    "Payments",
    "Check the amount first.",
    "₹90 requested · ₹80 received",
    "₹10 short · Review required",
  ],
  ["Overview", "Close the day.", "Cash ₹600 · UPI ₹350", "Collected ₹950"],
];
const languages = [
  "రెండు పాల ప్యాకెట్లు అమ్మాను.",
  "दो दूध के पैकेट बेच दिए।",
  "ಎರಡು ಹಾಲಿನ ಪ್ಯಾಕೆಟ್ ಮಾರಿದೆ.",
  "இரண்டு பால் பாக்கெட் விற்றேன்.",
  "I sold two milk packets.",
  "Do milk packets beche.",
];
export default function Studio() {
  const [chapter, setChapter] = useState(0);
  const [lang, setLang] = useState(0);
  const stage = useRef<HTMLDivElement>(null);
  const reduce = useReducedMotion();
  const { scrollY } = useScroll();
  const y = useTransform(scrollY, [0, 700], [0, reduce ? 0 : 38]);
  function tilt(e: React.PointerEvent<HTMLDivElement>) {
    const el = stage.current;
    if (!el || reduce || e.pointerType !== "mouse") return;
    const box = el.getBoundingClientRect();
    const x = (e.clientX - box.left) / box.width,
      y = (e.clientY - box.top) / box.height;
    el.style.setProperty("--mx", x * 100 + "%");
    el.style.setProperty("--my", y * 100 + "%");
    el.style.setProperty("--rx", (0.5 - y) * 9 + "deg");
    el.style.setProperty("--ry", (x - 0.5) * 12 + "deg");
  }
  const [title, command, items, total] = chapters[chapter];
  return (
    <div className="studio">
      <header>
        <Brand />
        <a href="#demo">How it works</a>
        <a href="#languages">Languages</a>
        <ThemeSwitcher />
        <Link to="/login">Sign in</Link>
        <Link className="buy" to="/register">
          Get started
        </Link>
      </header>
      <main>
        <section className="showroom">
          <motion.div
            className="hero-copy"
            initial={
              reduce ? false : { opacity: 0, y: 12, filter: "blur(4px)" }
            }
            animate={{ opacity: 1, y: 0, filter: "blur(0px)" }}
            transition={{ duration: 0.45 }}
          >
            <span className="voice-label">
              <AudioLines size={18} /> Voice billing for kirana stores
            </span>
            <h1>
              Your shop.
              <br />
              <em>Just talk.</em>
            </h1>
            <p>
              Speak a sale in your language. Review the bill, update stock and
              keep track of Khata in one place.
            </p>
            <div>
              <Link className="buy" to="/register">
                Set up your shop <ArrowUpRight size={18} />
              </Link>
              <a href="#demo">
                Try the demo <ArrowDown size={16} />
              </a>
            </div>
          </motion.div>
          <div
            className="market-art"
            ref={stage}
            onPointerMove={tilt}
            onPointerLeave={() => stage.current?.removeAttribute("style")}
          >
            <motion.div className="basket-space" style={{ y }}>
              <div className="basket-plane">
                <img
                  src="/market-basket.webp"
                  alt="A green kirana basket filled with groceries"
                  width="720"
                  height="720"
                  fetchPriority="high"
                />
                <div className="sample-voice">
                  <AudioLines size={22} /> &ldquo;Two milks, one bread.&rdquo;
                </div>
                <div className="sample-slip">
                  <b>
                    <ReceiptText size={16} /> Sample bill
                  </b>
                  <span>
                    Milk &times; 2 <strong>&#8377;60</strong>
                  </span>
                  <span>
                    Bread <strong>&#8377;30</strong>
                  </span>
                  <b>
                    Total <strong>&#8377;90</strong>
                  </b>
                </div>
              </div>
            </motion.div>
          </div>
        </section>
        <section id="demo">
          <small>AT THE COUNTER &nbsp; / &nbsp; SAMPLE DATA</small>
          <h2>See how it works.</h2>
          <nav>
            {chapters.map(([label], i) => (
              <button
                key={label}
                aria-pressed={chapter === i}
                onClick={() => setChapter(i)}
              >
                {label}
              </button>
            ))}
          </nav>
          <div className="counter-demo">
            <CounterView
              model={
                [
                  "receipt-printer",
                  "inventory-shelf",
                  "khata-ledger",
                  "payment-phone",
                  "pos-terminal",
                ][chapter]
              }
            />
            <article aria-live="polite">
              <motion.div
                key={chapter}
                initial={reduce ? false : { opacity: 0, y: 6 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ duration: 0.22 }}
              >
                <small>
                  0{chapter + 1} / {title}
                </small>
                <h2>{command}</h2>
                <p>{items}</p>
                <strong>{total}</strong>
              </motion.div>
            </article>
          </div>
        </section>
        <section id="languages">
          <CounterView model="dukaansaathi-store" />
          <div>
            <h2>Speak your language.</h2>
            <select
              aria-label="Example language"
              value={lang}
              onChange={(e) => setLang(Number(e.target.value))}
            >
              {["తెలుగు", "हिन्दी", "ಕನ್ನಡ", "தமிழ்", "English", "Hinglish"].map(
                (l, i) => (
                  <option key={l} value={i}>
                    {l}
                  </option>
                ),
              )}
            </select>
            <p aria-live="polite">{languages[lang]}</p>Example bill · Two milk
            packets · ₹60
          </div>
        </section>
        <footer>
          <h2>Start with a conversation.</h2>
          <Link className="buy" to="/register">
            Get started ↗
          </Link>{" "}
          <Link to="/privacy-policy">Privacy</Link>{" "}
          <Link to="/terms-of-service">Terms</Link>
        </footer>
      </main>
    </div>
  );
}

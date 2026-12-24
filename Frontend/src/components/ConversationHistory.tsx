import { useEffect, useRef, useState } from "react";
import * as Sheet from "@radix-ui/react-dialog";
import { CalendarDays, History, Mic, X } from "lucide-react";
import { aiApi, type ConversationTurn as Turn } from "../api/aiApi";
import { useAuth } from "../context/AuthContext";
import "./conversation.css";

const zone = { timeZone: "Asia/Kolkata" };
const clock = new Intl.DateTimeFormat("en-IN", {
  ...zone,
  hour: "numeric",
  minute: "2-digit",
});
const dayLabel = new Intl.DateTimeFormat("en-IN", {
  ...zone,
  weekday: "short",
  day: "numeric",
  month: "short",
  year: "numeric",
});
const today = () => new Intl.DateTimeFormat("sv-SE", zone).format(new Date());

export function mergeTurns(saved: Turn[], live: Turn[]) {
  const unique = new Map([...saved, ...live].map((item) => [item.id, item]));
  return [...unique.values()].sort(
    (a, b) => a.time - b.time || a.id.localeCompare(b.id),
  );
}

export function useHistoryPage(date = "") {
  const { token } = useAuth();
  const [items, setItems] = useState<Turn[]>([]);
  const [next, setNext] = useState<string | null>(null);
  const [before, setBefore] = useState<string>();
  const [attempt, retry] = useState(0);
  const [failed, setFailed] = useState(false);
  const [loading, setLoading] = useState(true);
  useEffect(() => {
    let current = true;
    setLoading(true);
    setFailed(false);
    if (!before) setItems([]);
    aiApi
      .history(date, before)
      .then((page) => {
        if (!current) return;
        setItems((old) => mergeTurns(before ? old : [], page.turns));
        setNext(page.next);
      })
      .catch(() => {
        if (current) setFailed(true);
      })
      .finally(() => {
        if (current) setLoading(false);
      });
    return () => {
      current = false;
    };
  }, [token, date, before, attempt]);
  return {
    items,
    loading,
    failed,
    retry: () => retry(attempt + 1),
    more: next ? () => setBefore(next) : null,
  };
}

export function Thread({
  items,
  active = false,
}: {
  items: Turn[];
  active?: boolean;
}) {
  const area = useRef<HTMLDivElement>(null);
  const last = items.at(-1)?.id;
  useEffect(() => {
    const panel = area.current;
    if (active && panel) {
      const latest = panel.lastElementChild;
      panel.scrollTop =
        panel.scrollHeight -
        Math.max(panel.clientHeight, latest?.clientHeight ?? 0);
    }
  }, [last, active]);
  return (
    <div
      ref={area}
      role="region"
      aria-label={active ? "Recent conversations" : "Saved exchanges"}
      tabIndex={0}
      className={"chat-thread" + (active ? " recent-thread" : "")}
    >
      {items.map((turn, i) => (
        <article key={turn.id}>
          {items[i - 1]?.day !== turn.day && (
            <h3>
              {turn.day === today() ? "Today" : dayLabel.format(turn.time)}
            </h3>
          )}
          <div className="chat-question">
            <span>
              {turn.voice && <Mic size={13} aria-hidden />}You ·{" "}
              {clock.format(turn.time)}
            </span>
            <p>{turn.question}</p>
          </div>
          <div className="chat-answer">
            <img src="/navigation/logo.png" width="32" height="32" alt="" />
            <div>
              <span>DukaanSaathi</span>
              <p aria-live={active && last === turn.id ? "polite" : undefined}>
                {turn.answer}
              </p>
            </div>
          </div>
        </article>
      ))}
    </div>
  );
}

function SavedDay({ date, live }: { date: string; live: Turn[] }) {
  const page = useHistoryPage(date);
  const body = useRef<HTMLDivElement>(null);
  const positioned = useRef(false);
  useEffect(() => {
    if (!page.loading && !page.failed && !positioned.current && body.current) {
      body.current.scrollTop = body.current.scrollHeight;
      positioned.current = true;
    }
  }, [page.loading, page.failed]);
  const items = mergeTurns(
    page.items,
    live.filter((t) => !date || t.day === date),
  );
  return (
    <div className="history-body" ref={body}>
      {page.loading ? (
        <p role="status">Loading conversations…</p>
      ) : page.failed ? (
        <button onClick={page.retry}>Could not load history · Retry</button>
      ) : page.more ? (
        <button onClick={page.more}>Load older conversations</button>
      ) : (
        !items.length && (
          <p>
            {date
              ? "No conversations on this date."
              : "Your first conversation will appear here."}
          </p>
        )
      )}
      {items.length > 0 && <Thread items={items} />}
    </div>
  );
}

export function HistorySheet({ live }: { live: Turn[] }) {
  const [date, setDate] = useState("");
  return (
    <Sheet.Root>
      <Sheet.Trigger className="history-open">
        <History size={16} aria-hidden />
        History
      </Sheet.Trigger>
      <Sheet.Portal>
        <Sheet.Overlay className="history-shade" />
        <Sheet.Content className="history-sheet">
          <div className="history-title">
            <img
              src="/conversation-calendar.webp"
              width="76"
              height="76"
              alt=""
            />
            <div>
              <Sheet.Title>Conversation history</Sheet.Title>
              <Sheet.Description>Voice and text · India time</Sheet.Description>
            </div>
            <Sheet.Close aria-label="Close history">
              <X size={19} />
            </Sheet.Close>
          </div>
          <div className="history-days">
            <button aria-pressed={!date} onClick={() => setDate("")}>
              All dates
            </button>
            <button
              aria-pressed={date === today()}
              onClick={() => setDate(today())}
            >
              Today
            </button>
            <label>
              <CalendarDays size={16} aria-hidden />
              <input
                type="date"
                aria-label="Choose conversation date"
                max={today()}
                value={date}
                onChange={(e) => setDate(e.target.value)}
              />
            </label>
          </div>
          <SavedDay key={date} date={date} live={live} />
        </Sheet.Content>
      </Sheet.Portal>
    </Sheet.Root>
  );
}

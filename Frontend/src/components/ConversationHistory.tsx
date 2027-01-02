import { isAxiosError } from "axios";
import type { HistoryReader } from "../api/aiApi";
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

export function useHistoryPage(date = "", fallback?: HistoryReader) {
  const { token } = useAuth();
  const account = useRef(token);
  const [items, setItems] = useState<Turn[]>([]);
  const [next, setNext] = useState<string | null>(null);
  const [before, setBefore] = useState<string>();
  const [attempt, retry] = useState(0);
  const [failed, setFailed] = useState("");
  const [loading, setLoading] = useState(true);
  useEffect(() => {
    if (account.current !== token) {
      account.current = token;
      setItems([]);
      setBefore(undefined);
      setNext(null);
      if (before) return;
    }
    let current = true;
    setLoading(true);
    setFailed("");
    aiApi
      .history(date, before)
      .catch(async (error) => {
        const status = isAxiosError(error) ? error.response?.status : undefined;
        if (!current || !fallback || status === 401 || status === 403)
          throw error;
        try {
          return await fallback(date, before);
        } catch {
          throw error;
        }
      })
      .then((page) => {
        if (!current) return;
        setItems((old) => mergeTurns(before ? old : [], page.turns));
        setNext(page.next);
      })
      .catch((error) => {
        if (!current) return;
        const status = isAxiosError(error) ? error.response?.status : undefined;
        setFailed(
          status === 403
            ? "Sign in again to access history."
            : status === 404
              ? "History endpoint unavailable (404)."
              : status
                ? "History unavailable (" + status + ")."
                : "Could not reach conversation history.",
        );
      })
      .finally(() => {
        if (current) setLoading(false);
      });
    return () => {
      current = false;
    };
  }, [token, date, before, attempt, fallback]);
  return {
    items: account.current === token ? items : [],
    loading,
    failed,
    retry: () => retry(attempt + 1),
    more: next ? () => setBefore(next) : null,
  };
}

export function Thread({
  items,
  active = false,
  assistantName,
}: {
  items: Turn[];
  active?: boolean;
  assistantName?: string;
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
              <span>{assistantName || 'DukaanSaathi'}</span>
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

function SavedDay({
  assistantName,
  date,
  live,
  fallback,
}: {
  date: string;
  live: Turn[];
  assistantName?: string;
  fallback?: HistoryReader;
}) {
  const page = useHistoryPage(date, fallback);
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
        <button onClick={page.retry}>{page.failed} Retry</button>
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
      {items.length > 0 && <Thread assistantName={assistantName} items={items} />}
    </div>
  );
}

export function HistorySheet({
  assistantName,
  live,
  fallback,
}: {
  live: Turn[];
  assistantName?: string;
  fallback?: HistoryReader;
}) {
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
          <SavedDay assistantName={assistantName} key={date} date={date} live={live} fallback={fallback} />
        </Sheet.Content>
      </Sheet.Portal>
    </Sheet.Root>
  );
}

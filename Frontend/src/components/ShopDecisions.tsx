import { useEffect, useState } from "react";
import { ShoppingBasket, Wallet, ArrowUpRight } from "lucide-react";
import { Modal } from "./ui";
import { apiClient } from "../api/client";
import "./decisions.css";

type Supply = {
  productId: string;
  unit: string;
  cost: number;
  pack: number;
  lead: number;
  shelf: number;
  supplier: string;
};
type Line = {
  id: string;
  name: string;
  unit: string;
  stock: number;
  pace: number;
  supply: Supply | null;
  minimum: number;
  target: number;
  buy: number;
  spend: number;
  late: boolean;
  warning: string;
};
type Plan = { budget: number; spent: number; lines: Line[] };
type Claim = {
  id: string;
  customer: string;
  amount: number;
  reference: string | null;
  matched: boolean;
};
export type Summary = {
  date: string;
  cashSales: number;
  repayments: number;
  credit: number;
  other: number;
  claims: Claim[];
  unlinked: { reference: string; amount: number }[];
  issues: string[];
};
const rupee = new Intl.NumberFormat("en-IN", {
  style: "currency",
  currency: "INR",
  maximumFractionDigits: 2,
  minimumFractionDigits: 0,
});
const money = (n: number) => rupee.format(n);
const today = () =>
  new Intl.DateTimeFormat("sv-SE", { timeZone: "Asia/Kolkata" }).format(
    new Date(),
  );

export function DecisionLauncher({ type }: { type: "purchase" | "closing" }) {
  const [open, set] = useState(false);
  const buy = type === "purchase",
    title = buy ? "Purchase planner" : "Close the day";
  const Icon = buy ? ShoppingBasket : Wallet;
  return (
    <>
      <button className="decision-launch" onClick={() => set(true)}>
        <Icon size={24} aria-hidden />
        <span>
          <strong>{title}</strong>
          <small>
            {buy
              ? "Build a pack list within your budget"
              : "Check the cash drawer and review UPI receipts"}
          </small>
        </span>
        <ArrowUpRight size={20} aria-hidden />
      </button>
      <Modal open={open} onClose={() => set(false)} title={title} width="lg">
        {open && (buy ? <PurchasePanel /> : <ClosingPanel />)}
      </Modal>
    </>
  );
}

function BuyingDetails({ line, onSave }: { line: Line; onSave: () => void }) {
  const [saving, setSaving] = useState(false),
    [failed, setFailed] = useState(false);
  const current = line.supply;
  return (
    <form
      className="decision-fields"
      onSubmit={async (e) => {
        e.preventDefault();
        const d = new FormData(e.currentTarget);
        setSaving(true);
        setFailed(false);
        try {
          await apiClient.put("/decisions/supply", {
            productId: line.id,
            unit: line.unit,
            cost: Number(d.get("cost")),
            pack: Number(d.get("pack")),
            lead: Number(d.get("lead")),
            shelf: Number(d.get("shelf")),
            supplier: d.get("supplier"),
          });
          onSave();
        } catch {
          setFailed(true);
        } finally {
          setSaving(false);
        }
      }}
    >
      <label>
        Cost per pack (₹)
        <input
          name="cost"
          required
          type="number"
          min=".01"
          step=".01"
          max="99999999.99"
          defaultValue={current?.cost}
        />
      </label>
      <label>
        Pack size ({line.unit})
        <input
          name="pack"
          required
          type="number"
          min=".001"
          max="999999.999"
          step=".001"
          defaultValue={current?.pack ?? 1}
        />
      </label>
      <label>
        Delivery days
        <input
          name="lead"
          required
          type="number"
          min="0"
          max="90"
          defaultValue={current?.lead ?? 1}
        />
      </label>
      <label>
        Shelf life (days, 0 if unknown)
        <input
          name="shelf"
          required
          type="number"
          min="0"
          max="3650"
          defaultValue={current?.shelf ?? 0}
        />
      </label>
      <label>
        Supplier (optional)
        <input
          name="supplier"
          maxLength={80}
          defaultValue={current?.supplier ?? ""}
        />
      </label>
      <button disabled={saving}>Save buying details</button>
      {failed && (
        <p role="alert">Could not save. Check the product and try again.</p>
      )}
    </form>
  );
}

export function PurchasePanel({ initial = 500 }: { initial?: number }) {
  const [budget, setBudget] = useState(String(initial)),
    [days, setDays] = useState("7");
  const [change, setChange] = useState(0);
  const [incoming, setIncoming] = useState<Record<string, number>>({});
  const [plan, setPlan] = useState<Plan>(),
    [version, refresh] = useState(0),
    [error, setError] = useState("");
  const [editing, edit] = useState(""),
    [filter, search] = useState("");
  useEffect(() => {
    let active = true;
    setError("");
    const timer = setTimeout(() => {
      if (
        !budget ||
        !days ||
        !Number.isInteger(+days) ||
        +days < 1 ||
        +days > 60 ||
        +budget < 0 ||
        +budget > 10000000 ||
        !/^\d+(\.\d{1,2})?$/.test(budget)
      ) {
        setError("Enter a budget and 1 to 60 days.");
        return;
      }
      apiClient
        .post<Plan>(
          "/decisions/plan",
          { budget: +budget, days: +days, incoming, change },
          { timeout: 12000 },
        )
        .then((res) => {
          if (!Array.isArray(res.data.lines)) throw Error();
          if (active) setPlan(res.data);
        })
        .catch(() => {
          if (active)
            setError(
              "Could not calculate. Check incoming quantities and retry.",
            );
        });
    }, 300);
    return () => {
      active = false;
      clearTimeout(timer);
    };
  }, [budget, days, incoming, version, change]);
  const reset = () => {
    setPlan(undefined);
    refresh((v) => v + 1);
  };
  return (
    <div className="decision">
      <p>Plan stock for the days after delivery. No order is placed.</p>
      <div className="decision-fields">
        <label>
          Budget (₹)
          <input
            type="number"
            min="0"
            step=".01"
            value={budget}
            onChange={(e) => {
              setPlan(undefined);
              setBudget(e.target.value);
            }}
          />
        </label>
        <label>
          Days to cover
          <input
            type="number"
            min="1"
            max="60"
            value={days}
            onChange={(e) => {
              setPlan(undefined);
              setDays(e.target.value);
            }}
          />
        </label>
      </div>
      <label>
        Demand adjustment · {change > 0 ? "+" : ""}
        {change}% (festival or quiet period)
        <input
          type="range"
          min="-50"
          max="200"
          step="5"
          value={change}
          onChange={(e) => {
            setPlan(undefined);
            setChange(+e.target.value);
          }}
        />
      </label>
      {error ? (
        <p role="alert">
          {error} <button onClick={reset}>Retry</button>
        </p>
      ) : !plan ? (
        <p role="status">Checking sales and pack sizes…</p>
      ) : (
        <>
          <div className="decision-total" role="status">
            <span>
              Proposed spend<strong>{money(plan.spent)}</strong>
            </span>
            <span>
              Left to spend<strong>{money(plan.budget - plan.spent)}</strong>
            </span>
          </div>
          <details>
            <summary>How this estimate works</summary>
            <p>
              Daily demand averages the last 7 and up to 28 Indian business days
              with equal weight. The target covers delivery time, selected days
              and minimum stock, less stock and incoming units. Whole packs are
              ranked by coverage per rupee before reserves. This estimate
              assumes steady sales. Incoming quantities apply to this plan only.
              Check festivals, stockouts and pending deliveries.
            </p>
          </details>
          {plan.lines.some((l) => l.buy > 0) && (
            <details>
              <summary>View purchase list</summary>
              <pre>
                {plan.lines
                  .filter((l) => l.buy)
                  .map((l) =>
                    [
                      l.supply?.supplier,
                      l.name,
                      l.buy + " × " + l.supply?.pack + " " + l.unit,
                      money(l.spend),
                    ]
                      .filter(Boolean)
                      .join(" · "),
                  )
                  .join("\n")}
              </pre>
            </details>
          )}
          <input
            type="search"
            placeholder="Find a product"
            aria-label="Find a product to plan"
            value={filter}
            onChange={(e) => search(e.target.value)}
          />
          {plan.lines.length === 0 && <p>Add inventory to get started.</p>}
          {plan.lines
            .filter((l) => l.name.toLowerCase().includes(filter.toLowerCase()))
            .map((l) => (
              <article key={l.id}>
                <div className="decision-row">
                  <strong>{l.name}</strong>
                  <b>
                    {l.buy} {l.buy === 1 ? "pack" : "packs"} · {money(l.spend)}
                  </b>
                </div>
                <small>
                  {l.stock} {l.unit} on hand · {Number(l.pace.toFixed(3))}{" "}
                  {l.unit}/day · minimum {l.minimum}
                </small>
                {l.supply && (
                  <p>
                    {l.supply.supplier} {money(l.supply.cost)} per{" "}
                    {l.supply.pack} {l.unit} · {l.supply.lead} days to deliver
                  </p>
                )}
                {l.warning && <p className="review-note">{l.warning}</p>}
                {l.late && (
                  <p className="review-note">
                    May run out before delivery. Check earlier supply.
                  </p>
                )}
                {l.target > l.buy && (
                  <p>
                    {l.target - l.buy} more{" "}
                    {l.target - l.buy === 1 ? "pack" : "packs"} needed beyond
                    this budget.
                  </p>
                )}
                <div className="decision-fields">
                  <label>
                    Incoming ({l.unit})
                    <input
                      type="number"
                      min="0"
                      step=".001"
                      defaultValue={incoming[l.id] ?? 0}
                      onBlur={(e) => {
                        if (!e.target.checkValidity()) {
                          e.target.reportValidity();
                          return;
                        }
                        const value = +e.target.value;
                        if (value !== (incoming[l.id] ?? 0)) {
                          setPlan(undefined);
                          setIncoming((old) => ({ ...old, [l.id]: value }));
                        }
                      }}
                    />
                  </label>
                  <button onClick={() => edit(editing === l.id ? "" : l.id)}>
                    {editing === l.id
                      ? "Cancel"
                      : l.supply
                        ? "Edit buying details"
                        : "Set pack cost"}
                  </button>
                </div>
                {editing === l.id && (
                  <BuyingDetails
                    line={l}
                    onSave={() => {
                      edit("");
                      reset();
                    }}
                  />
                )}
              </article>
            ))}
        </>
      )}
    </div>
  );
}

export function ClosingPanel({ initial }: { initial?: Summary }) {
  const [date, setDate] = useState(initial?.date ?? today()),
    [summary, setSummary] = useState(initial);
  const [version, refresh] = useState(0),
    [failed, fail] = useState(false);
  useEffect(() => {
    if (!date) return;
    let active = true;
    fail(false);
    apiClient
      .get<Summary>("/decisions/close", { params: { date }, timeout: 12000 })
      .then((res) => {
        if (res.data.date !== date || !Array.isArray(res.data.claims))
          throw Error();
        if (active) setSummary(res.data);
      })
      .catch(() => {
        if (active) fail(true);
      });
    return () => {
      active = false;
    };
  }, [date, version]);
  return (
    <div className="decision">
      <label>
        Business date · India
        <input
          type="date"
          value={date}
          max={today()}
          onChange={(e) => {
            setDate(e.target.value);
            setSummary(undefined);
          }}
        />
      </label>
      {failed && (
        <p role="alert">
          Could not refresh.{" "}
          <button onClick={() => refresh((v) => v + 1)}>Retry</button>
        </p>
      )}
      {summary ? (
        <Drawer key={date} data={summary} />
      ) : (
        !failed && (
          <p role="status">
            {date ? "Checking payment records…" : "Choose a date"}
          </p>
        )
      )}
    </div>
  );
}

function Drawer({ data: d }: { data: Summary }) {
  const [amounts, set] = useState(["0", "0", "0", "", "0"]);
  const valid = amounts.every((s) => /^\d{1,10}(\.\d{1,2})?$/.test(s));
  const [opening, extra, out, count, refund] = amounts.map((s) =>
    Math.round(+s * 100),
  );
  const expected =
    Math.round(d.cashSales * 100) +
    Math.round(d.repayments * 100) +
    opening +
    extra -
    out -
    refund;
  const difference = count - expected;
  const pending = d.claims.filter((c) => !c.matched);
  return (
    <>
      <div className="decision-total">
        <span>
          Cash at checkout<strong>{money(d.cashSales)}</strong>
        </span>
        <span>
          Cash repayments<strong>{money(d.repayments)}</strong>
        </span>
      </div>
      <p>
        New Khata {money(d.credit)} · Card {money(d.other)}. Both excluded from
        cash.
      </p>
      <div className="decision-fields">
        {[
          "Opening float",
          "Other cash in",
          "Expenses & withdrawals",
          "Counted cash",
          "Cash refunds",
        ].map((label, i) => (
          <label key={label}>
            {label} (₹)
            <input
              type="number"
              min="0"
              step=".01"
              placeholder="Enter amount"
              value={amounts[i]}
              onChange={(e) =>
                set(amounts.map((v, j) => (i === j ? e.target.value : v)))
              }
            />
          </label>
        ))}
      </div>
      <div role="status" className="decision-total">
        <span>
          Expected cash
          <strong>
            {amounts.every(
              (s, i) => i === 3 || /^\d{1,10}(\.\d{1,2})?$/.test(s),
            )
              ? money(expected / 100)
              : "—"}
          </strong>
        </span>
        <span>
          Drawer check
          <strong>
            {!valid
              ? "Check amounts"
              : !difference
                ? "Balanced"
                : money(Math.abs(difference) / 100) +
                  (difference < 0 ? " short" : " over")}
          </strong>
        </span>
      </div>
      <small>
        Read-only check. Review unrecorded movements before drawing conclusions.
        Counts stay on this screen.
      </small>
      <h3>UPI · {pending.length} to check</h3>
      <ReceiptReview data={d} />
      {d.claims.map((c) => (
        <article key={c.id}>
          <div className="decision-row">
            <strong>
              {c.customer || "Customer"} · {money(c.amount)}
            </strong>
            <b>{c.matched ? "Verified" : "Review"}</b>
          </div>
          <small>
            Ref {c.id} {c.reference && " · " + c.reference}
          </small>
        </article>
      ))}
      {d.unlinked.map((r) => (
        <p className="review-note" key={r.reference}>
          Unlinked receipt {r.reference} · {money(r.amount)}. Check against the
          provider.
        </p>
      ))}
      {d.issues.map((issue, i) => (
        <p className="review-note" key={i}>
          {issue}
        </p>
      ))}
      <small>
        Matching amounts alone cannot verify a payment. Check bank settlement
        separately.
      </small>
    </>
  );
}

// A local comparison is evidence for review only. It never updates payment status.
function ReceiptReview({ data }: { data: Summary }) {
  const [rows, setRows] = useState<string[]>([]);
  const [error, setError] = useState("");
  return (
    <details>
      <summary>Compare a redacted receipt file</summary>
      <p>
        Use a CSV of successful UPI receipts for this shop and date. Include
        only the header and fields shown. Leave the bill ID blank if unknown.
        The file stays on this device.
      </p>
      <pre>
        date,billId,reference,amount{"\n"}
        {data.date},,UTR123,150.00
      </pre>
      <label>
        Receipt CSV
        <input
          type="file"
          accept=".csv,text/csv"
          onChange={async (e) => {
            const file = e.target.files?.[0];
            setRows([]);
            setError("");
            if (!file) return;
            try {
              if (file.size > 512000) throw Error();
              const [title, ...body] = (await file.text())
                .trim()
                .split(/\r?\n/);
              if (
                title.trim() !== "date,billId,reference,amount" ||
                !body.length ||
                body.length > 1000
              )
                throw Error();
              const parsed = body.map((line) => {
                const fields = line.split(",").map((v) => v.trim());
                const [date, id, ref, amount] = fields;
                if (
                  fields.length !== 4 ||
                  date !== data.date ||
                  !/^[\w.-]{0,120}$/.test(id) ||
                  !/^[\w.-]{1,100}$/.test(ref) ||
                  !/^\d{1,10}(\.\d{1,2})?$/.test(amount) ||
                  +amount <= 0
                )
                  throw Error();
                return { id, ref, amount: Math.round(+amount * 100) };
              });
              setRows(
                parsed.map(({ id, ref, amount }) => {
                  const label = ref + " · " + money(amount / 100) + " · ";
                  if (
                    parsed.filter(
                      (row) => row.ref === ref || (id && row.id === id),
                    ).length !== 1
                  )
                    return label + "Duplicate reference or bill. Review.";
                  const candidates = data.claims.filter(
                    (c) => c.id === id || c.reference === ref,
                  );
                  if (candidates.length !== 1)
                    return label + "No unique link. Review.";
                  const match = candidates[0];
                  if (
                    (id && match.id !== id) ||
                    (match.reference && match.reference !== ref) ||
                    Math.round(match.amount * 100) !== amount
                  )
                    return label + "Reference or amount differs. Review.";
                  return (
                    label +
                    "File agrees with " +
                    match.id +
                    ". Check settlement."
                  );
                }),
              );
            } catch {
              setError(
                "Check the date, four columns and amounts. Use up to 1,000 rows and 500 KB.",
              );
            }
          }}
        />
      </label>
      {error && <p role="alert">{error}</p>}
      <div role="status">
        {rows.map((row, i) => (
          <p key={i}>{row}</p>
        ))}
      </div>
    </details>
  );
}

export function CorrectionName({ id }: { id: string }) {
  const [value, setValue] = useState(""),
    [status, setStatus] = useState(""),
    [saving, save] = useState(false);
  useEffect(() => {
    let active = true;
    apiClient
      .get<Record<string, string>>("/decisions/names", { timeout: 7000 })
      .then((r) => {
        if (active) setValue(r.data[id] ?? "");
      })
      .catch(() => {
        if (active) setStatus("Could not load saved names.");
      });
    return () => {
      active = false;
    };
  }, [id]);
  return (
    <details className="decision">
      <summary>Voice correction name</summary>
      <form
        className="decision-fields"
        onSubmit={async (e) => {
          e.preventDefault();
          save(true);
          try {
            await apiClient.put(
              "/decisions/names",
              { productId: id, name: value },
              { timeout: 8000 },
            );
            setStatus(
              value.trim()
                ? "Name saved for bill corrections."
                : "Name removed.",
            );
          } catch {
            setStatus(
              "Could not save. Use a unique name with 2 to 40 English letters or spaces.",
            );
          } finally {
            save(false);
          }
        }}
      >
        <label>
          Spoken name
          <input
            placeholder="e.g. daily grain"
            value={value}
            maxLength={40}
            onChange={(e) => {
              setValue(e.target.value);
              setStatus("");
            }}
          />
        </label>
        <button disabled={saving}>
          {value.trim() ? "Approve name" : "Remove name"}
        </button>
      </form>
      <small>
        Use an English or transliterated name to correct a draft by voice. Clear
        and save to remove.
      </small>
      <p role="status">{status}</p>
    </details>
  );
}

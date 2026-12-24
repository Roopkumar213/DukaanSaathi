import { useTranslation } from "react-i18next";
import { useApp } from "../store";
const links = ["overview", "sales", "ai-assistant", "inventory", "khata"] as const;
export function MobileNav() {
  const { page, navigate } = useApp();
  const { t } = useTranslation();
  return (
    <nav className="mobile-dock" aria-label="Shop shortcuts">
      {links.map((id) => (
        <button
          key={id}
          aria-label={t(
            id === "ai-assistant" ? "nav.aiAssistant" : "nav." + id,
          )}
          aria-current={page === id ? "page" : undefined}
          onClick={() => navigate(id)}
        >
          <img width="32" height="32" src={`/navigation/${id}.png?v=prosperity`} alt="" />
          <span>{t(id === "ai-assistant" ? "nav.aiAssistant" : "nav." + id)}</span>
        </button>
      ))}
    </nav>
  );
}

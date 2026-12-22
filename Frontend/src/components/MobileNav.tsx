import { House, Receipt, AudioLines, Boxes, BookOpen } from "lucide-react";
import { useTranslation } from "react-i18next";
import { useApp } from "../store";
const links = [
  ["overview", House],
  ["sales", Receipt],
  ["ai-assistant", AudioLines],
  ["inventory", Boxes],
  ["khata", BookOpen],
] as const;
export function MobileNav() {
  const { page, navigate } = useApp();
  const { t } = useTranslation();
  return (
    <nav className="mobile-dock" aria-label="Shop shortcuts">
      {links.map(([id, Icon]) => (
        <button
          key={id}
          aria-label={t(
            id === "ai-assistant" ? "nav.aiAssistant" : "nav." + id,
          )}
          aria-current={page === id ? "page" : undefined}
          onClick={() => navigate(id)}
        >
          <Icon size={21} />
        </button>
      ))}
    </nav>
  );
}

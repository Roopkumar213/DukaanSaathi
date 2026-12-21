import { House, Boxes, BookOpen, AudioLines, ReceiptText } from 'lucide-react';
import { useTranslation } from 'react-i18next';
import { useApp } from '../store';
export function MobileNav() {
  const { page, navigate } = useApp();
  const { t } = useTranslation();
  const links = [
    ['overview', House, 'overview'],
    ['sales', ReceiptText, 'sales'],
    ['ai-assistant', AudioLines, 'aiAssistant'],
    ['inventory', Boxes, 'inventory'],
    ['khata', BookOpen, 'khata'],
  ] as const;
  return (
    <nav className="dock">
      {links.map(([id, Icon, key]) => (
        <button key={id} onClick={() => navigate(id)} aria-current={id === page ? 'page' : undefined}>
          <Icon />
          <span>{t('nav.' + key)}</span>
        </button>
      ))}
    </nav>
  );
}

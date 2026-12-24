import * as Dialog from '@radix-ui/react-dialog';
import { ShopMark } from "./ShopMark";
import {ChevronLeft,ChevronRight} from 'lucide-react';
import { useState } from 'react';
import { useApp, Page } from '../store';
import { useAuth } from '../context/AuthContext';
import { useTranslation } from 'react-i18next';

const NAV_ITEMS: { id: Page; key: string }[] = [
  { id: 'overview',      key: 'nav.overview' },
  { id: 'sales',         key: 'nav.sales' },
  { id: 'inventory',     key: 'nav.inventory' },
  { id: 'khata',         key: 'nav.khata' },
  { id: 'payments',      key: 'nav.payments' },
  { id: 'ai-assistant',  key: 'nav.aiAssistant' },
  { id: 'activity',      key: 'nav.activity' },
  { id: 'reports', key: 'nav.reports' },
];

export default function Sidebar() {
  const { page, navigate } = useApp();
  const { user, logout } = useAuth();
  const { t } = useTranslation();
  const [collapsed,setCollapsed]=useState(false);
  const [mobileOpen, setMobileOpen] = useState(false);

  const initials = user?.fullName
    ? user.fullName.split(' ').map(n => n[0]).join('').substring(0, 2).toUpperCase()
    : 'DK';

  const shopDisplay = user?.shopName || '';

  const SidebarContent = () => (
    <aside className="market-rail w-[220px] flex-shrink-0 flex flex-col h-full" style={{ background: 'linear-gradient(170deg,#083e3d,#072628)' }}>
      {/* Logo */}
      <div className="px-5 pt-6 pb-5">
        <div className="flex items-center gap-2.5">
          <ShopMark />
          <div>
            <p className="text-white font-semibold text-[15px] leading-tight">{t('common.appName')}</p>
            <p className="text-[#9DBBB9] text-[10px] leading-tight mt-0.5">{t('common.tagline')}</p>
          </div>
        </div>
      </div>

      {/* Shop info — only shown if shop name exists */}
      {shopDisplay && (
        <div className="shop-identity mx-3 mb-4 px-3 py-2.5 rounded-[9px]" style={{ background: 'rgba(255,255,255,0.05)' }}>
          <p className="text-white text-xs font-medium truncate">{shopDisplay}</p>
          <div className="flex items-center gap-1.5 mt-1">
            <img className="shrink-0" width="20" height="20" src="/navigation/online.png" alt="" />
            <span className="text-[#9DBBB9] text-[11px]">{t('common.online')}</span>
          </div>
        </div>
      )}

      {/* Nav */}
      <nav className="flex-1 px-2 flex flex-col gap-0.5 overflow-y-auto" aria-label="Main navigation">
        {NAV_ITEMS.map(item => (
          <button
            key={item.id} title={t(item.key)} aria-label={t(item.key)}
            onClick={() => { navigate(item.id); setMobileOpen(false); }}
            aria-current={page === item.id ? 'page' : undefined}
            className={`w-full flex items-center gap-3 px-3 py-2.5 rounded-[8px] text-sm font-medium transition-all duration-150 cursor-pointer text-left
              ${page === item.id
                ? 'bg-[#1E3A5F] text-white'
                : 'text-[#94A3B8] hover:bg-white/5 hover:text-white'
              }`}
          >
            <img className="shop-icon" width="32" height="32" alt="" src={`/navigation/${item.id}.png?v=prosperity`} />
            {t(item.key)}
          </button>
        ))}
      </nav>

      {/* Bottom */}
      <div className="px-2 pb-4 mt-2 flex flex-col gap-0.5">
        <button
          aria-label={t('nav.settings')} title={t('nav.settings')}
          onClick={() => { navigate('settings'); setMobileOpen(false); }}
          aria-current={page === 'settings' ? 'page' : undefined}
          className={`w-full flex items-center gap-3 px-3 py-2.5 rounded-[8px] text-sm font-medium transition-all duration-150 cursor-pointer text-left
            ${page === 'settings' ? 'bg-[#1E3A5F] text-white' : 'text-[#94A3B8] hover:bg-white/5 hover:text-white'}`}
        >
          <img className="shop-icon" width="32" height="32" alt="" src="/navigation/settings.png?v=prosperity" />
          {t('nav.settings')}
        </button>
        <div className="mt-2 px-3 py-2 flex items-center justify-between gap-2 rounded-[9px]" style={{ background: 'rgba(255,255,255,0.05)' }}>
          <div className="flex items-center gap-2 min-w-0">
            <div className="w-7 h-7 rounded-full bg-[#00786C] flex items-center justify-center text-white text-xs font-semibold flex-shrink-0">
              {initials}
            </div>
            <div className="min-w-0">
              <p className="text-white text-xs font-medium truncate">{user?.fullName || t('common.shopOwner')}</p>
            </div>
          </div>
          <button
            onClick={logout}
            title={t('nav.signOut')}
            aria-label={t('nav.signOut')}
            className="text-[#9DBBB9] hover:text-white p-1 rounded hover:bg-white/10 transition-colors cursor-pointer"
          >
            <svg width="15" height="15" viewBox="0 0 16 16" fill="none">
              <path d="M6 2H3a1 1 0 0 0-1 1v10a1 1 0 0 0 1 1h3M10 11l3-3-3-3M13 8H5" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round"/>
            </svg>
          </button>
        </div>
      </div>
    </aside>
  );

  return (
    <>
      {/* Desktop sidebar */}
      <div className={"desktop-sidebar hidden md:flex h-screen sticky top-0 "+(collapsed?"collapsed":"")}><button className="collapse-control" aria-expanded={!collapsed} aria-label={collapsed?"Expand sidebar":"Collapse sidebar"} onClick={()=>setCollapsed(!collapsed)}>{collapsed?<ChevronRight size={16}/>:<ChevronLeft size={16}/>}</button>
        <SidebarContent />
      </div>

      <Dialog.Root open={mobileOpen} onOpenChange={setMobileOpen}>
      <div className="md:hidden fixed top-0 left-0 z-40">
        <Dialog.Trigger
          aria-label="Open navigation menu"
          className="m-3 w-9 h-9 flex items-center justify-center rounded-[8px] bg-[#0F172A] text-white"
        >
          <svg width="16" height="16" viewBox="0 0 16 16" fill="none">
            <path d="M2 4h12M2 8h12M2 12h12" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round"/>
          </svg>
        </Dialog.Trigger>
      </div>

      <Dialog.Portal>
        <Dialog.Overlay className="sheet-overlay"/>
        <Dialog.Content className="nav-drawer" aria-describedby={undefined}>
          <Dialog.Title className="sr-only">Shop navigation</Dialog.Title>
          <SidebarContent/>
          <Dialog.Close className="drawer-close" aria-label="Close navigation"><ChevronLeft size={18}/></Dialog.Close>
        </Dialog.Content>
      </Dialog.Portal>
      </Dialog.Root>
    </>
  );
}

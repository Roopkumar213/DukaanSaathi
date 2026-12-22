import { Theme } from '../components/Brand';

import { SectionHeader, Input, Button, Card, Divider } from '../components/ui';
import { useAuth } from '../context/AuthContext';
import { useApp } from '../store';
import { useTranslation } from 'react-i18next';
import { SUPPORTED_LANGUAGES, LangCode } from '../i18n/i18n';

export default function Settings() {
  const { user, logout } = useAuth();
  const { navigate } = useApp();
  const { t, i18n } = useTranslation();

  const shopName = user?.shopName || '';
  const ownerName = user?.fullName || '';
  const email = user?.email || '';
  const lang = i18n.language.split('-')[0];
  function handleLangChange(code: LangCode) {
    i18n.changeLanguage(code);
    // Persisted automatically via i18next-browser-languagedetector localStorage cache
  }

  return (
    <div className="shop-preferences max-w-[1100px] mx-auto p-6 flex flex-col gap-6">
      <SectionHeader title={t('settings.title')} />

      {/* Shop Profile */}
      <div>
        <h2 className="text-xs font-semibold uppercase tracking-wider text-[#586270] mb-2">{t('settings.storeProfile')}</h2>
        <Card padding="md" className="space-y-4">
          <Input
            label={t('settings.shopName')}
            value={shopName}
            readOnly
            placeholder="Your Store Name"
          />
          <Input
            label={t('settings.ownerName')}
            value={ownerName}
            readOnly
            placeholder="Owner Full Name"
          />
          <Input
            label={t('settings.email')}
            value={email}
            disabled
            className="bg-[#F6F7F9] text-[#586270] cursor-not-allowed"
          />
        </Card>
      </div>

      {/* Preferences & AI Settings */}
      <div>
        <h2 className="text-xs font-semibold uppercase tracking-wider text-[#586270] mb-2">{t('settings.aiLocalization')}</h2>
        <Card padding="md" className="space-y-4">
          <div className="flex flex-col gap-1.5">
            <label className="text-xs font-medium text-[#343D47]">{t('settings.interfaceLanguage')}</label>
            <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
              {SUPPORTED_LANGUAGES.map(({ code, nativeLabel }) => (
                <button
                  key={code}
                  onClick={() => handleLangChange(code as LangCode)}
                  type="button"
                  className={`py-2 px-3 rounded-[6px] text-xs font-medium border transition-colors cursor-pointer ${
                    lang === code
                      ? 'bg-[#273440] text-white border-[#273440]'
                      : 'bg-white text-[#343D47] border-[#E2E5E9] hover:border-[#D4DCE3]'
                  }`}
                >
                  {nativeLabel}
                </button>
              ))}
            </div>
            <p className="text-[11px] text-[#646F7C]">{t('settings.languageNote')}</p>
          </div>

          <Divider />

          <div className="flex items-center justify-between">
            <div>
              <p className="text-sm font-medium text-[#1C222B]">{t('settings.currency')}</p>
              <p className="text-xs text-[#586270]">{t('settings.currencyNote')}</p>
            </div>
            <span className="text-xs font-semibold text-[#1C222B] bg-[#F6F7F9] border border-[#E2E5E9] px-3 py-1 rounded-[6px]">
              {t('settings.currencyValue')}
            </span>
          </div>
        </Card>
      </div>

      <div className="flex items-center justify-between">
        Dark mode
        <Theme />
      </div>
      {/* Legal & Compliance */}
      <div>
        <h2 className="text-xs font-semibold uppercase tracking-wider text-[#586270] mb-2">{t('settings.legal')}</h2>
        <Card padding="md" className="space-y-3">
          <div className="flex items-center justify-between">
            <div>
              <p className="text-sm font-medium text-[#1C222B]">{t('settings.termsOfService')}</p>
              <p className="text-xs text-[#586270]">{t('settings.termsDesc')}</p>
            </div>
            <button
              type="button"
              onClick={() => navigate('terms-of-service')}
              className="text-xs font-semibold text-[#273440] hover:text-[#151C23] hover:underline cursor-pointer"
            >
              {t('settings.viewTerms')}
            </button>
          </div>

          <Divider />

          <div className="flex items-center justify-between">
            <div>
              <p className="text-sm font-medium text-[#1C222B]">{t('settings.privacyPolicy')}</p>
              <p className="text-xs text-[#586270]">{t('settings.privacyDesc')}</p>
            </div>
            <button
              type="button"
              onClick={() => navigate('privacy-policy')}
              className="text-xs font-semibold text-[#273440] hover:text-[#151C23] hover:underline cursor-pointer"
            >
              {t('settings.viewPrivacy')}
            </button>
          </div>
        </Card>
      </div>

      {/* Account Actions */}
      <div className="flex items-center justify-between pt-2">
        <Button variant="secondary" size="sm" onClick={logout} className="text-[#DC2626] hover:bg-[#FEE2E2] border-[#E2E5E9]">
          {t('settings.signOut')}
        </Button>
      </div>
    </div>
  );
}

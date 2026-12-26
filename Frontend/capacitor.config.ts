import type { CapacitorConfig } from '@capacitor/cli';
const config: CapacitorConfig = {
 appId: 'in.dukaansaathi.shop',
 appName: 'DukaanSaathi',
 webDir: 'dist',
 server: { androidScheme: 'https' },
 android: { allowMixedContent: false },
};
export default config;

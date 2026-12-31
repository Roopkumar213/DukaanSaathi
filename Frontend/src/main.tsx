import React from 'react'
import { Capacitor } from '@capacitor/core'
import { installKeyboardLayout } from './keyboardLayout'
if (Capacitor.isNativePlatform()) {
  document.documentElement.classList.add('native')
  installKeyboardLayout()
}
import ReactDOM from 'react-dom/client'
import App from './App'
import '@fontsource-variable/dm-sans'
import '@fontsource-variable/fraunces/wght-italic.css'
import './index.css'
import './aurora.css'
import './retail.css'
import './shop.css'
import './i18n/i18n' // Initialize i18n before rendering

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>,
)

document.documentElement.dataset.theme=localStorage.getItem('aurora-theme') || (matchMedia('(prefers-color-scheme: dark)').matches?'dark':'light');

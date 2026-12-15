import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { registerSW } from 'virtual:pwa-register'
import App from './App'
import './styles/fonts.css'
import './styles/tokens.css'
import './styles/app.css'

// Dev only: ?safe=47 fakes the iPhone status-bar inset so screens line up with the screenshots.
if (import.meta.env.DEV) {
  const safe = new URLSearchParams(location.search).get('safe')
  if (safe) {
    const root = document.documentElement.style
    root.setProperty('--safe-top', `${Number(safe)}px`)
    root.setProperty('--safe-bottom', '34px')
    root.setProperty('--tabbar-bottom', '22px')
  }
}

// autoUpdate: a new version takes over on the next launch, silently.
registerSW({ immediate: true })

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
)

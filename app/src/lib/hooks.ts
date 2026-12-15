import { useEffect, useState } from 'react'
import { getToday, msUntilMidnight } from './date'
import type { DateKey } from './types'

/** Local today. Recomputed on foreground and at the next local midnight. */
export function useToday(): DateKey {
  const [today, setToday] = useState(getToday)
  useEffect(() => {
    let timer = 0
    const refresh = () => setToday(getToday())
    const arm = () => {
      window.clearTimeout(timer)
      timer = window.setTimeout(() => {
        refresh()
        arm()
      }, msUntilMidnight())
    }
    const onVisible = () => {
      if (document.visibilityState === 'visible') {
        refresh()
        arm()
      }
    }
    arm()
    document.addEventListener('visibilitychange', onVisible)
    window.addEventListener('pageshow', onVisible)
    return () => {
      window.clearTimeout(timer)
      document.removeEventListener('visibilitychange', onVisible)
      window.removeEventListener('pageshow', onVisible)
    }
  }, [])
  return today
}

export function useHashRoute(): [string, (r: string) => void] {
  const read = () => (location.hash.replace(/^#/, '') || '/today').replace(/\/$/, '') || '/today'
  const [route, setRoute] = useState(read)
  useEffect(() => {
    const on = () => setRoute(read())
    window.addEventListener('hashchange', on)
    return () => window.removeEventListener('hashchange', on)
  }, [])
  return [route, (r) => { location.hash = r }]
}

export function prefersReducedMotion(): boolean {
  return typeof matchMedia !== 'undefined' && matchMedia('(prefers-reduced-motion: reduce)').matches
}

export function isStandalone(): boolean {
  return (
    (typeof matchMedia !== 'undefined' && matchMedia('(display-mode: standalone)').matches) ||
    (navigator as unknown as { standalone?: boolean }).standalone === true
  )
}

export function isIOS(): boolean {
  const ua = navigator.userAgent
  return /iPhone|iPad|iPod/.test(ua) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1)
}

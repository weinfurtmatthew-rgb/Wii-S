import { type ReactNode, useCallback, useEffect, useRef, useState } from 'react'
import { SheetCtx } from './sheetCtx'
import { prefersReducedMotion } from '../lib/hooks'


interface Props {
  label: string
  height?: number
  onClosed: () => void
  /** Called when closed by scrim, swipe or Escape (not by close()). */
  onDismiss?: () => void
  children: ReactNode
  alert?: boolean
}

/** Bottom sheet: scrim, grabber, slide up/down, swipe to dismiss, Escape. */
export function Sheet({ label, height = 520, onClosed, onDismiss, children, alert }: Props) {
  const [closing, setClosing] = useState(false)
  const ref = useRef<HTMLDivElement>(null)
  const closedRef = useRef(false)
  const prevFocus = useRef<Element | null>(null)

  const close = useCallback(() => {
    if (closedRef.current) return
    closedRef.current = true
    setClosing(true)
    window.setTimeout(onClosed, prefersReducedMotion() ? 80 : 280)
  }, [onClosed])

  const dismiss = useCallback(() => {
    if (closedRef.current) return
    onDismiss?.()
    close()
  }, [close, onDismiss])

  useEffect(() => {
    prevFocus.current = document.activeElement
    const el = ref.current
    // Focus the sheet itself unless something inside already took focus (autofocus).
    if (el && !el.contains(document.activeElement)) el.focus({ preventScroll: true })
    return () => {
      if (prevFocus.current instanceof HTMLElement) prevFocus.current.focus({ preventScroll: true })
    }
  }, [])

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') dismiss()
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [dismiss])

  // swipe down on the grabber zone
  const drag = useRef<{ y: number; dy: number } | null>(null)
  const onDown = (e: React.PointerEvent) => {
    drag.current = { y: e.clientY, dy: 0 }
    ;(e.currentTarget as HTMLElement).setPointerCapture(e.pointerId)
  }
  const onMove = (e: React.PointerEvent) => {
    if (!drag.current || !ref.current) return
    drag.current.dy = Math.max(0, e.clientY - drag.current.y)
    ref.current.style.transform = `translateY(${drag.current.dy}px)`
    ref.current.style.animation = 'none'
  }
  const onUp = () => {
    const d = drag.current
    drag.current = null
    if (!d || !ref.current) return
    if (d.dy > 90) {
      ref.current.style.transform = ''
      dismiss()
    } else {
      ref.current.style.transition = 'transform 200ms var(--motion-ease)'
      ref.current.style.transform = ''
      window.setTimeout(() => ref.current && (ref.current.style.transition = ''), 220)
    }
  }

  return (
    <SheetCtx.Provider value={{ close }}>
      <div className={`sheet-layer${closing ? ' closing' : ''}`}>
        <div className="scrim" onClick={dismiss} />
        <div
          ref={ref}
          className="sheet"
          role={alert ? 'alertdialog' : 'dialog'}
          aria-modal="true"
          aria-label={label}
          tabIndex={-1}
          style={{ ['--h' as string]: `${height}px` }}
        >
          <div className="grab-zone" onPointerDown={onDown} onPointerMove={onMove} onPointerUp={onUp} onPointerCancel={onUp}>
            <span className="grabber" aria-hidden="true" />
          </div>
          <div className="body">{children}</div>
        </div>
      </div>
    </SheetCtx.Provider>
  )
}

import { Sheet } from '../components/Sheet'
import { useSheet } from '../components/sheetCtx'

interface Props {
  title: string
  text?: string
  confirmLabel: string
  cancelLabel?: string
  onConfirm: () => void
  onClosed: () => void
}

export function ConfirmSheet({ title, text, confirmLabel, cancelLabel = 'Cancel', onConfirm, onClosed }: Props) {
  return (
    <Sheet label={title} height={290} alert onClosed={onClosed}>
      <Body {...{ title, text, confirmLabel, cancelLabel, onConfirm }} />
    </Sheet>
  )
}

function Body({ title, text, confirmLabel, cancelLabel, onConfirm }: Omit<Props, 'onClosed'>) {
  const { close } = useSheet()
  return (
    <>
      <h1 className="sheet-title" style={{ fontSize: 30, marginTop: 20 }}>{title}</h1>
      {text && <p className="confirm-text">{text}</p>}
      <div className="flex1" />
      <div className="confirm-actions">
        <button type="button" className="btn-primary" onClick={() => { close(); onConfirm() }}>{confirmLabel}</button>
        <button type="button" className="btn-text press" style={{ alignSelf: 'center' }} onClick={close}>{cancelLabel}</button>
      </div>
    </>
  )
}

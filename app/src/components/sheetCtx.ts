import { createContext, useContext } from 'react'

export const SheetCtx = createContext<{ close: () => void } | null>(null)

export const useSheet = () => {
  const c = useContext(SheetCtx)
  if (!c) throw new Error('useSheet outside Sheet')
  return c
}

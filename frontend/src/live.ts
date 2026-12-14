import { createContext, useEffect, useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'

export function useLive(token: string) {
  const queries = useQueryClient()
  const [connected, setConnected] = useState(false)
  useEffect(() => {
    let socket: WebSocket
    let stopped = false
    let timeout = 0
    let attempts = 0
    const sync = () => queries.invalidateQueries()
    function connect() {
      const ws = new WebSocket(
        (location.protocol === 'https:' ? 'wss://' : 'ws://') + location.host + '/ws',
        ['council.v1', 'bearer.' + token],
      )
      socket = ws
      ws.onopen = () => {
        if (stopped) return
        attempts = 0
        setConnected(true)
        sync()
      }
      ws.onmessage = ({ data }) => {
        if (stopped) return
        let id: number
        try {
          id = JSON.parse(data).discussionId
        } catch {
          return
        }
        queries.invalidateQueries({ queryKey: ['discussions'] })
        if (Number.isInteger(id)) queries.invalidateQueries({ queryKey: ['detail', id] })
      }
      ws.onclose = () => {
        if (stopped) return
        setConnected(false)
        timeout = window.setTimeout(connect, Math.min(1000 * 2 ** attempts++, 15000))
      }
    }
    connect()
    return () => {
      stopped = true
      window.clearTimeout(timeout)
      socket.close()
    }
  }, [token, queries])
  return connected
}

export function useDraft(key: string, initial = '') {
  const [value, setValue] = useState(() => sessionStorage.getItem(key) ?? initial)
  function change(text: string) {
    if (text) sessionStorage.setItem(key, text)
    else sessionStorage.removeItem(key)
    setValue(text)
  }
  return [value, change] as const
}

export const ErrorContext = createContext('')

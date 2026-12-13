import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { createRoot } from 'react-dom/client'
import { QueryClient, QueryClientProvider, useQuery } from '@tanstack/react-query'
import {
  ArrowRight,
  Eye,
  EyeOff,
  KeyRound,
  LoaderCircle,
  LockKeyhole,
  UserRound,
  Monitor,
} from 'lucide-react'
import '@fontsource-variable/inter'
import '@fontsource-variable/manrope'
import './style.css'
import { api, type Client } from './api'
import { Artwork } from './Artwork'
import { Workspace } from './Workspace'

const key = 'council.session'
interface Session {
  token: string
  expires: number
}

function loadSession(): Session | null {
  try {
    const saved = JSON.parse(sessionStorage.getItem(key) || 'null')
    return saved?.token && saved.expires > Date.now() ? saved : null
  } catch {
    return null
  }
}

function Login({ expired, onLogin }: { expired: boolean; onLogin: (session: Session) => void }) {
  const [visible, setVisible] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const values = new FormData(e.currentTarget)
    setBusy(true)
    setError('')
    try {
      const result = await api('', () => {}).login(
        String(values.get('username')).trim(),
        String(values.get('password')),
      )
      onLogin({ token: result.accessToken, expires: Date.now() + result.expiresIn * 1000 })
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }
  return (
    <main className="login">
      <section className="illustration">
        <div className="brand">
          <img src="/mark.svg" alt="" />
          Agent Council
        </div>
        <Artwork />
        <span className="machine">
          <Monitor size={16} /> Локальный режим
        </span>
      </section>
      <section className="enter">
        <form onSubmit={submit} className="login-form">
          <div className="login-icon">
            <LockKeyhole size={23} />
          </div>
          <h1>Вход в консоль</h1>
          <p className="muted">
            {expired
              ? 'Сессия истекла. Войдите снова, чтобы продолжить.'
              : 'Введите данные своей учётной записи.'}
          </p>
          <label>
            Логин
            <span className="field">
              <UserRound />
              <input name="username" required autoComplete="username" placeholder="Имя пользователя" />
            </span>
          </label>
          <label>
            Пароль
            <span className="field">
              <KeyRound />
              <input
                name="password"
                type={visible ? 'text' : 'password'}
                autoComplete="current-password"
                required
                placeholder="Введите пароль"
              />
              <button
                className="icon"
                type="button"
                aria-label={visible ? 'Скрыть пароль' : 'Показать пароль'}
                onClick={() => setVisible(!visible)}
              >
                {visible ? <EyeOff /> : <Eye />}
              </button>
            </span>
          </label>
          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
          <button className="primary" disabled={busy}>
            {busy ? (
              <>
                <LoaderCircle className="spin" />
                Входим…
              </>
            ) : (
              <>
                Войти <ArrowRight />
              </>
            )}
          </button>
        </form>
      </section>
    </main>
  )
}

function Authorized({ client, token, logout }: { client: Client; token: string; logout: () => void }) {
  const me = useQuery({ queryKey: ['me'], queryFn: ({ signal }) => client.me(signal) })
  if (!me.data)
    return (
      <div className="center">
        {me.error ? (
          <>
            <p role="alert">{me.error.message}</p>
            <button onClick={() => me.refetch()}>Повторить</button>
            <button onClick={logout}>Выйти</button>
          </>
        ) : (
          <LoaderCircle className="spin" />
        )}
      </div>
    )
  return <Workspace user={me.data} client={client} token={token} logout={logout} />
}

function App() {
  const [session, setSession] = useState(loadSession)
  const [expired, setExpired] = useState(false)
  function logout(timeout = false) {
    sessionStorage.removeItem(key)
    setExpired(timeout)
    setSession(null)
  }
  const queries = useMemo(
    () => new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: 10000 } } }),
    [session],
  )
  const client = useMemo(
    () =>
      api(session?.token || '', () => {
        if (session?.token === loadSession()?.token) logout(true)
      }),
    [session],
  )
  useEffect(() => {
    if (!session) return
    const id = window.setTimeout(() => logout(true), session.expires - Date.now())
    return () => {
      clearTimeout(id)
      queries.clear()
    }
  }, [session, queries])
  if (!session)
    return (
      <Login
        expired={expired}
        onLogin={(next) => {
          sessionStorage.setItem(key, JSON.stringify(next))
          setSession(next)
        }}
      />
    )
  return (
    <QueryClientProvider client={queries}>
      <Authorized client={client} token={session.token} logout={() => logout()} />
    </QueryClientProvider>
  )
}

createRoot(document.getElementById('root')!).render(<App />)

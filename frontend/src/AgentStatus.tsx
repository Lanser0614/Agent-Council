import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Check, CircleAlert, LoaderCircle, RefreshCw } from 'lucide-react'
import {
  agentNames,
  currentRun,
  hasAnswer,
  type Agent,
  type Client,
  type Discussion,
  type Message,
} from './api'
import { AgentIcon, Modal } from './Controls'

const agents = ['CODEX', 'CLAUDE'] as const

export function AgentHealth({ client }: { client: Client }) {
  const [open, setOpen] = useState(false)
  const check = useQuery({
    queryKey: ['agentStatus'],
    queryFn: ({ signal }) => client.agentStatus(signal),
    refetchInterval: 60000,
    staleTime: 30000,
    retry: false,
  })
  const rows = agents.map((agent) => {
    const result = check.isError ? undefined : check.data?.find((s) => s.agent === agent)
    const state = result ? (result.ready ? 'ready' : 'failed') : 'unknown'
    return {
      agent,
      state,
      detail: result?.detail ?? (check.isError ? 'Проверка недоступна' : 'Проверяем доступ…'),
    }
  })
  return (
    <>
      <button
        className="agent-check"
        aria-label="Статус агентов"
        title="Статус агентов"
        onClick={() => setOpen(true)}
      >
        {rows.map(({ agent, state, detail }) => (
          <span key={agent} className={state} title={agentNames[agent] + ' · ' + detail}>
            <i />
            {agent === 'CODEX' ? 'Codex' : 'Claude'}
          </span>
        ))}
      </button>
      {open && (
        <Modal title="Статус агентов" close={() => setOpen(false)}>
          {rows.map(({ agent, state, detail }) => (
            <div className="check-row" key={agent}>
              <AgentIcon agent={agent} />
              <div>
                <strong>{agentNames[agent]}</strong>
                <p className={state}>{detail}</p>
              </div>
            </div>
          ))}
          <small>Проверка выполняется на сервере без запросов к моделям.</small>
          <button disabled={check.isFetching} onClick={() => check.refetch()}>
            <RefreshCw className={check.isFetching ? 'spin' : ''} />
            Проверить снова
          </button>
        </Modal>
      )}
    </>
  )
}

export function duration(start: string, end: number) {
  const seconds = Math.max(0, Math.floor((end - Date.parse(start)) / 1000))
  return [Math.floor(seconds / 60), seconds % 60].map((n) => String(n).padStart(2, '0')).join(':')
}

function progress(d: Discussion, agent: Agent, messages: Message[]) {
  if (hasAnswer(d, messages, agent)) return { state: 'ready', label: 'Ответ получен', Icon: Check }
  if (d.status === 'PAUSED' || d.status === 'CANCELLED')
    return { state: 'unknown', label: 'Остановлен', Icon: CircleAlert }
  if (currentRun(d, agent)?.error || d.status === 'FAILED')
    return { state: 'failed', label: 'Ошибка', Icon: CircleAlert }
  if (d.status === 'IN_PROGRESS') return { state: 'pending', label: 'В работе', Icon: LoaderCircle }
  return { state: 'unknown', label: 'Нет ответа', Icon: CircleAlert }
}

export function AgentProgress({ d, messages }: { d: Discussion; messages: Message[] }) {
  const active = d.status === 'IN_PROGRESS'
  const [now, setNow] = useState(Date.now)
  useEffect(() => {
    if (!active) return
    setNow(Date.now())
    const timer = window.setInterval(() => setNow(Date.now()), 1000)
    return () => window.clearInterval(timer)
  }, [active, d.roundNumber])
  if (!d.roundNumber) return null
  return (
    <div className="agent-progress">
      {agents
        .filter((agent) => d.agents.includes(agent))
        .map((agent) => {
          const run = currentRun(d, agent)
          const { state, label, Icon } = progress(d, agent, messages)
          return (
            <span key={agent} className={state} title={run?.error || label}>
              <Icon className={state === 'pending' ? 'spin' : undefined} />
              <strong>{agent === 'CODEX' ? 'Codex' : 'Claude'}</strong>
              {label}
              {run && (run.finishedAt || active) && (
                <time>{duration(run.startedAt, run.finishedAt ? Date.parse(run.finishedAt) : now)}</time>
              )}
            </span>
          )
        })}
    </div>
  )
}

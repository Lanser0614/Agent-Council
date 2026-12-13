import { useState, type FormEvent } from 'react'
import {
  ArrowUp,
  Check,
  Circle,
  CircleDot,
  Download,
  FileCheck2,
  FileText,
  History,
  LoaderCircle,
  Pause,
  Play,
  Square,
  X,
} from 'lucide-react'
import {
  agentNames,
  hasAnswer,
  outcomes,
  statuses,
  type Action,
  type Client,
  type Detail,
  type Discussion,
} from './api'
import { Agents, DecisionForm, Modal, AgentIcon } from './Controls'
import { useDraft } from './live'
import { AppliedSkills } from './AgentConfig'
import { AgentProgress } from './AgentStatus'
import { Timeline } from './Timeline'

interface Props {
  detail: Detail
  client: Client
  busy: boolean
  draft: string
  run: (fn: () => Promise<unknown>) => Promise<boolean>
  panel: boolean
  togglePanel: () => void
}

export function DiscussionRoom({ detail, client, busy, run, draft, panel, togglePanel }: Props) {
  const { discussion: d, messages, decisions } = detail
  const [text, setText] = useDraft(draft + '.text')
  const [modal, setModal] = useState<'decision' | 'cancel' | 'history' | null>(null)
  const [exportError, setExportError] = useState('')
  const open = d.status === 'OPEN'
  const waiting = d.status === 'WAITING_FOR_DECISION'
  const active = d.status === 'IN_PROGRESS'
  const missing =
    waiting && d.agents.length === 2 ? d.agents.filter((agent) => !hasAnswer(d, messages, agent)) : []
  const failed = d.status === 'FAILED'
  const paused = d.status === 'PAUSED'
  const editable = open || paused
  const closed = ['RESOLVED', 'REJECTED', 'CANCELLED'].includes(d.status)
  const hasQuestion = messages.some((m) => m.authorType === 'USER')
  const close = () => setModal(null)
  const action = (v: Action) => run(() => client.action(d.id, v))
  async function send(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    if (text.trim() && !busy && (await run(() => client.send(d.id, text.trim())))) setText('')
  }
  async function download() {
    setExportError('')
    try {
      const file = await client.adr(d.id)
      const link = document.createElement('a')
      link.href = URL.createObjectURL(new Blob([file], { type: 'text/markdown;charset=utf-8' }))
      link.download = 'ADR-' + d.id + '.md'
      link.click()
      setTimeout(() => URL.revokeObjectURL(link.href), 1000)
    } catch (e) {
      setExportError((e as Error).message)
    }
  }
  return (
    <>
      <main className="room">
        <div className="room-heading">
          <div>
            <span className={'status ' + d.status}>{statuses[d.status]}</span>
            {d.roundNumber > 0 && (
              <small>
                Раунд {d.roundNumber} из {d.agents.length === 1 ? 1 : d.maxRounds}
              </small>
            )}
          </div>
          <h1>{d.title}</h1>
          <AgentProgress d={d} messages={messages} />
        </div>
        <Timeline messages={messages} d={d} />
        <div className="dock">
          {editable && (
            <form className="composer" onSubmit={send}>
              <textarea
                value={text}
                onChange={(e) => setText(e.target.value)}
                rows={2}
                maxLength={12000}
                placeholder={hasQuestion ? 'Добавьте уточнение…' : 'Напишите вопрос агентам…'}
                aria-label="Сообщение"
                readOnly={busy}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
                    e.preventDefault()
                    e.currentTarget.form?.requestSubmit()
                  }
                }}
              />
              <div className="between">
                <span className="mini-agents">
                  {d.agents
                    .slice()
                    .sort()
                    .map((agent) => (
                      <span title={agentNames[agent]} key={agent}>
                        <AgentIcon agent={agent} />
                      </span>
                    ))}
                  <small>{d.agents.length === 2 ? '2 агента' : agentNames[d.agents[0]]}</small>
                </span>
                <button
                  aria-label="Отправить сообщение"
                  title="Отправить сообщение"
                  disabled={busy || !text.trim()}
                  className="primary send"
                >
                  <ArrowUp />
                </button>
              </div>
            </form>
          )}
          <div className="actions">
            {waiting && (
              <span className={d.consensus ? 'positive' : 'muted'}>
                {d.consensus ? 'Есть консенсус' : 'Нужно ваше решение'}
              </span>
            )}
            {failed && <span className="warning">Не удалось завершить раунд</span>}
            {active && (
              <button disabled={busy} onClick={() => action('pause')}>
                <Pause />
                Пауза
              </button>
            )}
            {!closed && (
              <button className="ghost cancel" disabled={busy} onClick={() => setModal('cancel')}>
                <Square />
                Отменить
              </button>
            )}
            {missing.length === 1 && (
              <button disabled={busy} onClick={() => action('resume')}>
                <Play />
                Повторить · {agentNames[missing[0]]}
              </button>
            )}
            {waiting && (
              <button className="primary" disabled={busy} onClick={() => setModal('decision')}>
                <FileCheck2 />
                Принять решение
              </button>
            )}
            {(open || paused || failed) && hasQuestion && (
              <button
                className="primary"
                disabled={busy || (editable && !!text.trim())}
                title={editable && text.trim() ? 'Сначала отправьте сообщение' : ''}
                onClick={() => action(open ? 'start' : 'resume')}
              >
                {busy ? <LoaderCircle className="spin" /> : <Play />}
                {open ? 'Запустить обсуждение' : paused ? 'Продолжить' : 'Повторить раунд'}
              </button>
            )}
            {closed && decisions.length > 0 && (
              <button onClick={() => setModal('history')}>
                <History />
                История решений
              </button>
            )}
            {closed && decisions.length > 0 && (
              <button className="primary" onClick={download}>
                <Download />
                Скачать ADR
              </button>
            )}
          </div>
          {exportError && !modal && <p className="error">{exportError}</p>}
        </div>
      </main>
      {panel && (
        <>
          <button className="veil right-veil" onClick={togglePanel} aria-label="Скрыть детали" />
          <aside className="details">
            <div className="between">
              <h2>Детали</h2>
              <button className="icon" aria-label="Закрыть детали" onClick={togglePanel}>
                <X />
              </button>
            </div>
            <section>
              <h3>Участники</h3>
              <Agents
                disabled={!open || busy}
                selected={d.agents}
                change={(agents) => run(() => client.participants(d.id, agents))}
              />
            </section>
            <Rounds d={d} />
            <AppliedSkills discussion={d} />
            <section className="facts">
              <div>
                <span>Создано</span>
                <time>{new Date(d.createdAt).toLocaleDateString('ru-RU')}</time>
              </div>
              <div>
                <span>Сообщения</span>
                {messages.length}
              </div>
              <div>
                <span>Цикл</span>
                {d.cycle || '—'}
              </div>
            </section>
            {!closed && decisions.length > 0 && (
              <section className="stack">
                <button onClick={() => setModal('history')}>
                  <FileText />
                  Решения ({decisions.length})
                </button>
                <button className="ghost" onClick={download}>
                  <Download />
                  Скачать ADR
                </button>
              </section>
            )}
          </aside>
        </>
      )}
      {modal === 'decision' && (
        <Modal title="Решение по обсуждению" close={close} busy={busy}>
          <DecisionForm
            discussion={d}
            draft={draft + '.' + d.cycle}
            busy={busy}
            save={async (input) => {
              const ok = await run(() => client.decide(d.id, input))
              if (ok) close()
              return ok
            }}
          />
        </Modal>
      )}
      {modal === 'cancel' && (
        <Modal title="Отменить обсуждение?" close={close} busy={busy}>
          <p className="muted">История сохранится. Возобновить обсуждение после отмены не получится.</p>
          <div className="actions">
            <button disabled={busy} onClick={close}>
              Назад
            </button>
            <button
              className="danger"
              disabled={busy}
              onClick={async () => {
                if (await action('cancel')) close()
              }}
            >
              Отменить обсуждение
            </button>
          </div>
        </Modal>
      )}
      {modal === 'history' && (
        <Modal title="История решений" close={close}>
          {decisions
            .slice()
            .reverse()
            .map((item) => (
              <div className="decision" key={item.id}>
                <h3>
                  {outcomes[item.outcome]} · Цикл {item.cycle}
                </h3>
                <small>{new Date(item.createdAt).toLocaleString('ru-RU')}</small>
                <p>{item.summary}</p>
                {item.risks && (
                  <p>
                    <b>Риски</b> · {item.risks}
                  </p>
                )}
                {item.alternatives && (
                  <p>
                    <b>Альтернативы</b> · {item.alternatives}
                  </p>
                )}
              </div>
            ))}
          {exportError && <p className="error">{exportError}</p>}
          <button onClick={download}>
            <Download />
            Скачать ADR
          </button>
        </Modal>
      )}
    </>
  )
}

function Rounds({ d }: { d: Discussion }) {
  const steps = ['Анализ', 'Взаимная проверка', 'Консенсус'].slice(0, d.agents.length === 1 ? 1 : d.maxRounds)
  return (
    <section>
      <h3>Ход обсуждения</h3>
      <ol className="rounds">
        {steps.map((title, i) => {
          const done =
            d.roundNumber > i + 1 ||
            (d.roundNumber === i + 1 && ['RESOLVED', 'WAITING_FOR_DECISION', 'REJECTED'].includes(d.status))
          const current = !done && d.roundNumber === i + 1
          return (
            <li key={title} className={done ? 'done' : current ? 'current' : ''}>
              {done ? <Check /> : current ? <CircleDot /> : <Circle />}
              <div>
                <small>Раунд {i + 1}</small>
                {title}
              </div>
            </li>
          )
        })}
      </ol>
    </section>
  )
}

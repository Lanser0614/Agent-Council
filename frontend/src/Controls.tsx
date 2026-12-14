import { useContext, useEffect, useRef, useState, type ReactNode, type FormEvent } from 'react'
import { Asterisk, Check, CodeXml, FolderGit2, LoaderCircle, Plus, X } from 'lucide-react'
import {
  agentNames,
  type Agent,
  type DecisionInput,
  type Discussion,
  type NewDiscussion,
  type Outcome,
  type Project,
} from './api'
import { ErrorContext, useDraft } from './live'

export function AgentIcon({ agent }: { agent: Agent }) {
  return (
    <span className={'avatar ' + agent.toLowerCase()}>
      {agent === 'CLAUDE' ? <Asterisk strokeWidth={3} /> : <CodeXml />}
    </span>
  )
}

export function Modal({
  title,
  children,
  close,
  busy = false,
}: {
  title: string
  children: ReactNode
  close: () => void
  busy?: boolean
}) {
  const error = useContext(ErrorContext)
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const dialog = ref.current!
    dialog.showModal()
    return () => dialog.close()
  }, [])
  return (
    <dialog
      ref={ref}
      aria-label={title}
      onCancel={(e) => {
        e.preventDefault()
        if (!busy) close()
      }}
      onClick={(e) => {
        if (e.target === ref.current && !busy) close()
      }}
    >
      <div className="modal-inner">
        <div className="between">
          <h2>{title}</h2>
          <button className="icon" disabled={busy} onClick={close} aria-label="Закрыть">
            <X />
          </button>
        </div>
        {error && (
          <p role="alert" className="error">
            {error}
          </p>
        )}
        {children}
      </div>
    </dialog>
  )
}

export function ProjectForm({ save, busy }: { save: (name: string, path: string) => void; busy: boolean }) {
  const [name, setName] = useState('')
  const [path, setPath] = useState('.')
  return (
    <form
      className="stack"
      onSubmit={(e) => {
        e.preventDefault()
        save(name.trim(), path.trim())
      }}
    >
      <label>
        Название проекта
        <input
          placeholder="Название репозитория"
          required
          maxLength={200}
          value={name}
          onChange={(e) => setName(e.target.value)}
        />
      </label>
      <label>
        Путь к Git-репозиторию
        <input required maxLength={255} value={path} onChange={(e) => setPath(e.target.value)} />
        <span className="help">
          Точка обозначает корневую папку из настроек сервера. Для вложенного проекта укажите путь к нему.
        </span>
      </label>
      <button className="primary" disabled={busy || !name.trim() || !path.trim()}>
        <FolderGit2 />
        Добавить проект
      </button>
    </form>
  )
}

export function Agents({
  selected,
  change,
  disabled,
}: {
  selected: Agent[]
  change: (next: Agent[]) => void
  disabled?: boolean
}) {
  return (
    <div className="agents">
      {(['CODEX', 'CLAUDE'] as Agent[]).map((agent) => {
        const on = selected.includes(agent)
        return (
          <button
            type="button"
            key={agent}
            aria-pressed={on}
            disabled={disabled || (on && selected.length === 1)}
            onClick={() => change(on ? selected.filter((a) => a !== agent) : [...selected, agent])}
          >
            <AgentIcon agent={agent} />
            {agentNames[agent]}
            <span className="tick">{on && <Check />}</span>
          </button>
        )
      })}
    </div>
  )
}

export function CreateDiscussion({
  project,
  save,
  busy,
  draft,
}: {
  project: Project
  save: (v: NewDiscussion) => Promise<boolean>
  busy: boolean
  draft: string
}) {
  const [title, setTitle] = useDraft(draft + '.title')
  const [question, setQuestion] = useDraft(draft + '.question')
  const [agents, setAgents] = useState<Agent[]>(['CODEX', 'CLAUDE'])
  const [rounds, setRounds] = useState(3)
  async function submit(e: FormEvent) {
    e.preventDefault()
    const ok = await save({
      projectId: project.id,
      title: title.trim(),
      firstMessage: question.trim() || undefined,
      agents,
      maxRounds: agents.length === 1 ? 1 : rounds,
    })
    if (ok) {
      setTitle('')
      setQuestion('')
    }
  }
  return (
    <form className="create-form stack" onSubmit={submit}>
      <div>
        <span className="eyebrow">
          <FolderGit2 size={15} />
          {project.name}
        </span>
        <h1>Новое обсуждение</h1>
      </div>
      <label>
        Тема
        <input
          placeholder="Например, выбор базы данных"
          required
          maxLength={255}
          value={title}
          onChange={(e) => setTitle(e.target.value)}
        />
      </label>
      <label>
        Первый вопрос
        <textarea
          rows={5}
          placeholder="Опишите задачу, ограничения и ожидаемый результат…"
          value={question}
          maxLength={12000}
          onChange={(e) => setQuestion(e.target.value)}
        />
      </label>
      <div>
        <h3>Участники</h3>
        <Agents selected={agents} change={setAgents} />
      </div>
      <div className="between">
        <h3>Максимум раундов</h3>
        <div className="segments">
          {[1, 2, 3].map((n) => (
            <button
              type="button"
              key={n}
              aria-pressed={(agents.length === 1 ? 1 : rounds) === n}
              disabled={n > 1 && agents.length === 1}
              onClick={() => setRounds(n)}
            >
              {n}
            </button>
          ))}
        </div>
      </div>
      <div className="create-bottom">
        <p className="help">Агенты начнут работу после запуска обсуждения.</p>
        <button className="primary" disabled={busy || !title.trim()}>
          {busy ? <LoaderCircle className="spin" /> : <Plus />}Создать обсуждение
        </button>
      </div>
    </form>
  )
}

export function DecisionForm({
  discussion,
  initialSummary,
  save,
  busy,
  draft,
}: {
  discussion: Discussion
  initialSummary?: string
  save: (input: DecisionInput) => Promise<boolean>
  busy: boolean
  draft: string
}) {
  const [outcome, setOutcome] = useState<Outcome>('APPROVE')
  const [version] = useState(discussion.version)
  const [summary, setSummary] = useDraft(draft + '.summary', initialSummary)
  const [risks, setRisks] = useDraft(draft + '.risks')
  const [alternatives, setAlternatives] = useDraft(draft + '.alternatives')
  const options: Record<Outcome, string> = {
    APPROVE: 'Утвердить',
    REVISE: 'На доработку',
    REJECT: 'Отклонить',
  }
  async function submit(e: FormEvent) {
    e.preventDefault()
    const ok = await save({
      outcome,
      summary: summary.trim(),
      risks: risks.trim() || undefined,
      alternatives: alternatives.trim() || undefined,
      version,
    })
    if (ok) {
      setSummary('')
      setRisks('')
      setAlternatives('')
    }
  }
  return (
    <form className="stack" onSubmit={submit}>
      <div className="segments outcomes">
        {(Object.keys(options) as Outcome[]).map((value) => (
          <button
            key={value}
            type="button"
            aria-pressed={outcome === value}
            onClick={() => setOutcome(value)}
          >
            {options[value]}
          </button>
        ))}
      </div>
      <label>
        {outcome === 'REVISE'
          ? 'Что нужно доработать?'
          : outcome === 'REJECT'
            ? 'Причина отклонения'
            : 'Итоговое решение'}
        <textarea
          rows={4}
          maxLength={12000}
          required
          value={summary}
          onChange={(e) => setSummary(e.target.value)}
        />
      </label>
      <label>
        Риски
        <textarea rows={2} maxLength={12000} value={risks} onChange={(e) => setRisks(e.target.value)} />
      </label>
      <label>
        Альтернативы
        <textarea
          rows={2}
          maxLength={12000}
          value={alternatives}
          onChange={(e) => setAlternatives(e.target.value)}
        />
      </label>
      {version !== discussion.version && (
        <p className="error">Обсуждение изменилось. Закройте форму и проверьте последние сообщения.</p>
      )}
      <button
        disabled={busy || !summary.trim() || version !== discussion.version}
        className={outcome === 'REJECT' ? 'danger' : 'primary'}
      >
        {outcome === 'REVISE' ? 'Вернуть на доработку' : options[outcome] + ' решение'}
      </button>
    </form>
  )
}

import { useEffect, useRef, useState } from 'react'
import {
  AudioLines,
  ArrowUp,
  Check,
  CodeXml,
  Asterisk,
  UserRound,
  Mic,
  MicOff,
  Pause,
  Play,
  PhoneOff,
  Download,
  Settings2,
  Hand,
  Volume2,
  VolumeX,
  X,
  FileText,
  Captions,
} from 'lucide-react'
import { agentNames, statuses, type Agent, type Client, type Detail, type Message } from './api'
import { DecisionForm, Modal } from './Controls'
import { useDraft } from './live'
import { useWhisper } from './whisper'
import { useMeetVoice } from './meetVoice'
import './meet.css'

type Run = (fn: () => Promise<unknown>) => Promise<boolean>

export function CreateMeet({
  busy,
  save,
  close,
}: {
  busy: boolean
  save: (title: string) => Promise<boolean>
  close: () => void
}) {
  const [title, setTitle] = useState('')
  return (
    <Modal title="Создать Meet" busy={busy} close={close}>
      <form
        className="stack"
        onSubmit={(e) => {
          e.preventDefault()
          if (title.trim() && !busy) void save(title.trim())
        }}
      >
        <label>
          Тема встречи
          <input
            autoFocus
            placeholder="Например, архитектура сервиса"
            value={title}
            maxLength={255}
            required
            onChange={(e) => setTitle(e.target.value)}
          />
        </label>
        <p className="muted">
          Вы, Codex и Claude. Микрофон выключен. Агенты ответят по очереди после вашего вопроса.
        </p>
        <button className="primary" disabled={!title.trim() || busy}>
          <AudioLines />
          Создать Meet
        </button>
      </form>
    </Modal>
  )
}

function speaker(m: Message) {
  return m.agent ? agentNames[m.agent] : m.authorType === 'USER' ? 'Вы' : 'Система'
}

export function minutes({ discussion: d, messages, decisions }: Detail) {
  const decision = decisions.at(-1)
  const answers = messages.filter((m) => m.cycle === d.cycle && m.agent)
  const outcome =
    decision?.outcome === 'APPROVE'
      ? 'Утверждено'
      : decision?.outcome === 'REJECT'
        ? 'Отклонено'
        : 'Решение не утверждено'
  return [
    '# Meet — ' + d.title,
    '## ' + outcome,
    decision?.summary,
    decision?.risks && '### Риски\n\n' + decision.risks,
    decision?.alternatives && '### Альтернативы\n\n' + decision.alternatives,
    !decision && answers.length
      ? '## Последние предложения\n\n' + answers.map((m) => speaker(m) + ' — ' + m.text).join('\n\n')
      : '',
    '## Стенограмма',
    ...messages.map(
      (m) => '**' + speaker(m) + ' · ' + new Date(m.createdAt).toLocaleString('ru-RU') + '**\n\n' + m.text,
    ),
  ]
    .filter(Boolean)
    .join('\n\n')
}

interface Props {
  detail: Detail
  client: Client
  run: Run
  busy: boolean
  draft: string
  panel: boolean
  togglePanel: () => void
}
export function MeetRoom({ detail, client, run, busy, draft, panel, togglePanel }: Props) {
  const { discussion: d, messages, decisions } = detail
  const [text, setText] = useDraft(draft + '.text')
  const [dialog, setDialog] = useState<'end' | 'sound' | 'decision' | null>(null)
  const transcript = useRef<HTMLDivElement>(null)
  const ended = ['ENDED', 'CANCELLED', 'RESOLVED', 'REJECTED'].includes(d.status)
  const active = d.status === 'IN_PROGRESS'
  const paused = d.status === 'PAUSED'
  const waiting = d.status === 'WAITING_FOR_DECISION'
  const failed = d.status === 'FAILED'
  const whisper = useWhisper(client)
  const recording = whisper.phase !== 'idle'
  const voice = useMeetVoice(messages, ended || paused, recording)
  const listening = voice.listening || recording
  const voiceError = voice.error || whisper.error
  useEffect(() => {
    if (ended) whisper.abort()
  }, [ended])
  const current = voice.current
  const last = messages.at(-1)
  const caption = current || last
  const thinking = active ? (d.roundNumber === 1 ? 'CODEX' : 'CLAUDE') : null
  const agents: Agent[] = ['CODEX', 'CLAUDE']
  const latest = messages.filter((m) => m.cycle === d.cycle && m.agent)
  const follow = useRef(true)
  useEffect(() => {
    const el = transcript.current
    if (el && follow.current) el.scrollTop = el.scrollHeight
  }, [last?.id, panel])

  async function send(question: string) {
    if (busy || listening || !question.trim() || ended) return
    voice.stop()
    setText(question)
    if (await run(() => client.turn(d.id, d.cycle, question.trim()))) setText('')
  }
  function control(action: 'pause' | 'resume' | 'cancel') {
    voice.stop()
    whisper.abort()
    return run(() => client.action(d.id, action))
  }
  function download() {
    const url = URL.createObjectURL(new Blob([minutes(detail)], { type: 'text/markdown;charset=utf-8' }))
    const link = document.createElement('a')
    link.href = url
    link.download = 'Meet-' + d.id + '.md'
    link.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  }
  function microphone() {
    const accept = (words: string) => setText([text.trim(), words].filter(Boolean).join(' ').slice(0, 12000))
    if (!listening) {
      voice.stop()
      voice.clearError()
      whisper.clearError()
    }
    if ((whisper.enabled && !voice.allowRemote && !voice.listening) || recording) void whisper.dictate(accept)
    else voice.dictate(accept)
  }
  return (
    <>
      <main className="meet">
        <header className="meet-title">
          <div>
            <small>
              <AudioLines /> MEET ·{' '}
              {ended
                ? 'Завершена'
                : paused
                  ? 'Пауза'
                  : active
                    ? 'В работе'
                    : failed
                      ? 'Ошибка'
                      : '3 участника'}
            </small>
            <h1>{d.title}</h1>
          </div>
          <button
            className="icon"
            disabled={listening}
            aria-label="Настройки звука"
            title="Настройки звука"
            onClick={() => setDialog('sound')}
          >
            <Settings2 />
          </button>
        </header>
        <div className="meet-stage">
          {([...agents, 'USER'] as const).map((person) => {
            const user = person === 'USER'
            const talking = user ? listening : current?.agent === person
            const name = user ? 'Вы' : agentNames[person]
            const status = talking
              ? 'Говорит'
              : ended
                ? 'Встреча завершена'
                : user
                  ? 'Микрофон выключен'
                  : paused
                    ? 'Пауза'
                    : thinking === person
                      ? 'Готовит ответ…'
                      : failed && person === (d.roundNumber === 1 ? 'CODEX' : 'CLAUDE')
                        ? 'Ошибка'
                        : active && person === 'CLAUDE'
                          ? 'Ждёт очереди'
                          : 'Слушает'
            return (
              <div key={person} className={'meet-tile ' + person + (talking ? ' talking' : '')}>
                {user ? (
                  <span className="meet-corner">{talking ? <Mic /> : <MicOff />}</span>
                ) : (
                  <button
                    className="icon meet-corner"
                    disabled={!voice.available}
                    aria-label={(voice.muted[person] ? 'Включить звук ' : 'Выключить звук ') + name}
                    onClick={() => voice.toggle(person)}
                  >
                    {voice.muted[person] ? <VolumeX /> : <Volume2 />}
                  </button>
                )}
                <div className="meet-face">
                  {user ? <UserRound /> : person === 'CODEX' ? <CodeXml /> : <Asterisk />}
                </div>
                <div>
                  <strong>{name}</strong>
                  <small>
                    {talking && <AudioLines />}
                    {status}
                  </small>
                </div>
              </div>
            )
          })}
        </div>
        <div className="meet-caption" aria-live="polite">
          {listening ? (
            <>
              <strong>Вы</strong>
              {whisper.phase === 'decoding' ? 'Распознаю речь…' : voice.interim || 'Говорите…'}
            </>
          ) : caption ? (
            <>
              <strong>{speaker(caption)}</strong>
              {caption.text}
            </>
          ) : (
            <>
              <strong>Начните разговор</strong>Задайте вопрос голосом или текстом. Codex предложит решение,
              Claude прокомментирует его.
            </>
          )}
        </div>
        {voiceError && (
          <div className="meet-error" role="alert">
            {voiceError}
            <button
              className="icon"
              aria-label="Скрыть сообщение"
              onClick={() => {
                voice.clearError()
                whisper.clearError()
              }}
            >
              <X />
            </button>
          </div>
        )}
        {!voice.available && <small>Озвучка недоступна. Ответы появятся в стенограмме.</small>}
        {ended ? (
          <div className="meet-footer">
            <p>
              {statuses[d.status]}
              {decisions.length > 0 && ' · ' + decisions.at(-1)?.summary}
            </p>
            <button onClick={download}>
              <Download />
              Скачать протокол
            </button>
          </div>
        ) : (
          <>
            <form
              className="meet-compose"
              onSubmit={(e) => {
                e.preventDefault()
                void send(text)
              }}
            >
              <button
                type="button"
                className={listening ? 'recording' : ''}
                disabled={busy}
                title="Диктовка"
                aria-label={listening ? 'Закончить диктовку' : 'Включить микрофон'}
                onClick={microphone}
              >
                {listening ? <Mic /> : <MicOff />}
              </button>
              <textarea
                aria-label="Вопрос участникам"
                rows={2}
                maxLength={12000}
                readOnly={busy || listening}
                value={text}
                placeholder={active ? 'Уточните вопрос, чтобы перебить…' : 'Спросите Codex и Claude…'}
                onChange={(e) => setText(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
                    e.preventDefault()
                    e.currentTarget.form?.requestSubmit()
                  }
                }}
              />
              <button
                className="primary"
                aria-label="Отправить вопрос"
                disabled={busy || listening || !text.trim()}
              >
                <ArrowUp />
              </button>
            </form>
            <div className="meet-tools">
              <button
                aria-pressed={panel}
                title="Стенограмма"
                aria-label="Показать стенограмму"
                onClick={togglePanel}
              >
                <Captions />
              </button>
              {(active || current || listening) && (
                <button
                  disabled={busy}
                  onClick={() => {
                    if (active) void control('pause')
                    else {
                      voice.stop()
                      whisper.abort()
                    }
                  }}
                >
                  <Hand />
                  Перебить
                </button>
              )}
              {active && (
                <button aria-label="Пауза" title="Пауза" disabled={busy} onClick={() => control('pause')}>
                  <Pause />
                </button>
              )}
              {(paused || failed) && (
                <button disabled={busy || listening} onClick={() => control('resume')}>
                  <Play />
                  {paused ? 'Продолжить' : 'Повторить'}
                </button>
              )}
              {waiting && (
                <button
                  disabled={busy || listening}
                  onClick={() => {
                    voice.stop()
                    setDialog('decision')
                  }}
                >
                  <FileText />
                  Итог
                </button>
              )}
              <button
                className="meet-hang"
                disabled={busy}
                onClick={() => {
                  voice.stop()
                  whisper.abort()
                  setDialog('end')
                }}
              >
                <PhoneOff />
                Завершить
              </button>
            </div>
          </>
        )}
      </main>
      {panel && (
        <>
          <button className="veil right-veil" onClick={togglePanel} aria-label="Скрыть стенограмму" />
          <aside className="details meet-history">
            <div className="between">
              <h2>Стенограмма</h2>
              <button className="icon" aria-label="Закрыть стенограмму" onClick={togglePanel}>
                <X />
              </button>
            </div>
            <div
              className="meet-log"
              ref={transcript}
              onScroll={(e) => {
                const el = e.currentTarget
                follow.current = el.scrollHeight - el.scrollTop - el.clientHeight < 60
              }}
            >
              {!messages.length && <small>Здесь появятся вопросы и ответы.</small>}
              {messages.map((m) => (
                <article key={m.id}>
                  <div className="between">
                    <strong>{speaker(m)}</strong>
                    <small>
                      {new Date(m.createdAt).toLocaleTimeString('ru-RU', {
                        hour: '2-digit',
                        minute: '2-digit',
                      })}
                    </small>
                    {m.agent && (
                      <button
                        className="icon"
                        disabled={!voice.available || voice.muted[m.agent] || listening}
                        title="Прослушать"
                        aria-label={'Прослушать ' + speaker(m)}
                        onClick={() => voice.replay(m)}
                      >
                        <Volume2 />
                      </button>
                    )}
                  </div>
                  <p>{m.text}</p>
                </article>
              ))}
            </div>
            <button disabled={!messages.length} onClick={download}>
              <Download />
              Скачать протокол
            </button>
          </aside>
        </>
      )}
      {dialog === 'end' && (
        <Modal title="Завершить встречу?" busy={busy} close={() => setDialog(null)}>
          <p>
            Стенограмма сохранится. Незавершённые ответы будут остановлены. Решение можно утвердить перед
            завершением через «Итог».
          </p>
          <button
            className="meet-hang"
            disabled={busy}
            onClick={async () => {
              if (await control('cancel')) setDialog(null)
            }}
          >
            <PhoneOff />
            Завершить встречу
          </button>
        </Modal>
      )}
      {dialog === 'decision' && (
        <Modal title="Итог встречи" busy={busy} close={() => setDialog(null)}>
          <small>Черновик из последнего обмена репликами. Утверждение или отклонение завершит встречу.</small>
          <button
            type="button"
            disabled={busy || !!text.trim()}
            title={
              text.trim() ? 'Сначала отправьте или очистите черновик' : 'Запустить ещё один обмен репликами'
            }
            onClick={() => {
              setDialog(null)
              void send(
                'Подведите итог встречи по доступной истории. Сформулируйте общее предложение, главные риски и открытые вопросы. Не выдавайте предложение за утверждённое решение.',
              )
            }}
          >
            <AudioLines /> Запросить резюме у обоих агентов
          </button>
          <DecisionForm
            discussion={d}
            draft={draft + '.decision.' + d.cycle}
            busy={busy}
            initialSummary={latest
              .map((m) => speaker(m) + ' — ' + m.text)
              .join('\n\n')
              .slice(0, 12000)}
            save={async (input) => {
              const ok = await run(() => client.decide(d.id, input))
              if (ok) setDialog(null)
              return ok
            }}
          />
        </Modal>
      )}
      {dialog === 'sound' && (
        <Modal title="Настройки звука" close={() => setDialog(null)}>
          {agents.map((agent) => (
            <label key={agent}>
              {agentNames[agent]}
              <select
                value={voice.choices[agent]}
                onChange={(e) => voice.setChoices({ ...voice.choices, [agent]: e.target.value })}
              >
                <option value="">Автоматически</option>
                {voice.voices.map((v) => (
                  <option key={v.voiceURI} value={v.voiceURI}>
                    {v.name}
                  </option>
                ))}
              </select>
            </label>
          ))}
          <small>
            Озвучка использует русские голоса устройства. Если голос один, участники отличаются тембром и
            скоростью.
          </small>
          <small>
            {whisper.enabled
              ? 'Включён локальный Whisper. Нажмите микрофон ещё раз, чтобы закончить запись. Лимит 60 секунд.'
              : 'Для локальной диктовки используется распознавание браузера. Также можно настроить Whisper на сервере.'}
          </small>
          <label className="meet-remote">
            <input
              type="checkbox"
              checked={voice.allowRemote}
              onChange={(e) => voice.setAllowRemote(e.target.checked)}
            />
            Разрешить распознавание через сервис браузера
          </label>
          <small>
            По умолчанию диктовка локальная. При включении этой опции браузер может отправить аудио своему
            провайдеру. Проверьте распознанный текст перед отправкой агентам.
          </small>
          <button className="primary" onClick={() => setDialog(null)}>
            <Check />
            Готово
          </button>
        </Modal>
      )}
    </>
  )
}

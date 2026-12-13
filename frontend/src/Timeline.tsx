import { memo, useEffect, useRef, useState, type ComponentProps } from 'react'
import Markdown from 'react-markdown'
import gfm from 'remark-gfm'
import hljs from 'highlight.js/lib/core'
import java from 'highlight.js/lib/languages/java'
import sql from 'highlight.js/lib/languages/sql'
import php from 'highlight.js/lib/languages/php'
import json from 'highlight.js/lib/languages/json'
import typescript from 'highlight.js/lib/languages/typescript'
import bash from 'highlight.js/lib/languages/bash'
import python from 'highlight.js/lib/languages/python'
import yaml from 'highlight.js/lib/languages/yaml'
import 'highlight.js/styles/github-dark.css'
import { Check, Copy, Info, LoaderCircle, MessagesSquare, UserRound } from 'lucide-react'
import { duration } from './AgentStatus'
import { agentNames, currentRun, hasAnswer, type Discussion, type Message } from './api'
import { AgentIcon } from './Controls'

for (const [key, language] of Object.entries({ java, sql, php, json, typescript, bash, python, yaml }))
  hljs.registerLanguage(key, language)
hljs.registerAliases(['js', 'javascript', 'tsx', 'jsx'], { languageName: 'typescript' })
const clock = new Intl.DateTimeFormat('ru-RU', { hour: '2-digit', minute: '2-digit' })

function Code({ children, className }: ComponentProps<'code'>) {
  const lang = /language-([\w-]+)/.exec(className || '')?.[1]
  if (!lang || !hljs.getLanguage(lang)) return <code>{children}</code>
  // Only the highlighter's escaped output enters this block. Markdown HTML is disabled.
  const html = hljs.highlight(String(children), { language: lang }).value
  return <code className="hljs" dangerouslySetInnerHTML={{ __html: html }} />
}

function Vote({ text, cycle }: { text: string; cycle: number }) {
  let v
  try {
    const block = /^```(?:json)?[ \t]*\r?\n([\s\S]*?)\r?\n[ \t]*```$/i.exec(text.trim())
    v = JSON.parse(block?.[1] ?? text)
  } catch {
    return <RichText text={text} />
  }
  if (
    !v ||
    typeof v.summary !== 'string' ||
    !['AGREE', 'DISAGREE'].includes(v.position) ||
    !Array.isArray(v.objections) ||
    !Array.isArray(v.risks) ||
    ![...v.objections, ...v.risks].every((s) => typeof s === 'string')
  )
    return <RichText text={text} />
  const versionMatches = v.proposalVersion === cycle
  const agree = v.position === 'AGREE' && v.objections.length === 0 && versionMatches && !!v.summary.trim()
  return (
    <>
      <b className={agree ? 'positive' : 'warning'}>
        {agree
          ? 'Согласен с предложением'
          : v.objections.length || v.position === 'DISAGREE'
            ? 'Есть возражения'
            : !versionMatches
              ? 'Версия предложения не совпадает'
              : 'Нет резюме'}
      </b>
      <RichText text={v.summary} />
      {v.objections.length > 0 && (
        <p>
          <b>Возражения</b> · {v.objections.join(' • ')}
        </p>
      )}
      {v.risks.length > 0 && (
        <p>
          <b>Риски</b> · {v.risks.join(' • ')}
        </p>
      )}
    </>
  )
}

const RichText = memo(function RichText({ text }: { text: string }) {
  return (
    <Markdown
      skipHtml
      remarkPlugins={[gfm]}
      components={{
        code: Code,
        img: ({ alt }) => <span>{alt}</span>,
        a: ({ href, children }) =>
          href && /^https?:\/\//i.test(href) ? (
            <a href={href} target="_blank" rel="noopener noreferrer">
              {children}
            </a>
          ) : (
            <span>{children}</span>
          ),
      }}
    >
      {text}
    </Markdown>
  )
})

const Entry = memo(function Entry({ message, elapsed }: { message: Message; elapsed?: string }) {
  const [copy, setCopy] = useState<'ok' | 'failed' | null>(null)
  const agent = message.agent
  const user = message.authorType === 'USER'
  if (message.authorType === 'SYSTEM')
    return (
      <div className="system">
        <Info size={16} />
        {message.text}
      </div>
    )
  return (
    <article className="entry">
      {agent ? (
        <AgentIcon agent={agent} />
      ) : (
        <span className="avatar">
          <UserRound />
        </span>
      )}
      <div>
        <header>
          <strong>{agent ? agentNames[agent] : user ? 'Вы' : 'Агент'}</strong>
          <time title={new Date(message.createdAt).toLocaleString('ru-RU')}>
            {clock.format(new Date(message.createdAt))}
          </time>
          {elapsed && <small title="Время ответа">· {elapsed}</small>}
          <button
            className="icon copy"
            aria-label="Скопировать сообщение"
            title="Скопировать"
            onClick={async () => {
              try {
                await navigator.clipboard.writeText(message.text)
                setCopy('ok')
              } catch {
                setCopy('failed')
              }
              window.setTimeout(() => setCopy(null), 2000)
            }}
          >
            {copy === 'ok' ? <Check /> : <Copy />}
          </button>
          {copy === 'failed' && <span className="error">Нет доступа к буферу</span>}
        </header>
        {user ? (
          <p className="question">{message.text}</p>
        ) : (
          <div className="markdown">
            {message.roundNumber === 3 ? (
              <Vote text={message.text} cycle={message.cycle} />
            ) : (
              <RichText text={message.text} />
            )}
          </div>
        )}
      </div>
    </article>
  )
})

export function Timeline({ messages, d }: { messages: Message[]; d: Discussion }) {
  const scroll = useRef<HTMLDivElement>(null)
  const follow = useRef(true)
  const [unread, setUnread] = useState(false)
  const last = messages.at(-1)
  const pending = d.agents.filter(
    (agent) => !currentRun(d, agent)?.finishedAt && !hasAnswer(d, messages, agent),
  )
  useEffect(() => {
    const box = scroll.current!
    if (follow.current || last?.authorType === 'USER') box.scrollTop = box.scrollHeight
    else setUnread(true)
  }, [last?.id, last?.authorType, d.status])
  return (
    <div className="conversation">
      <div
        className="scroll"
        ref={scroll}
        onScroll={(e) => {
          const box = e.currentTarget
          follow.current = box.scrollHeight - box.scrollTop - box.clientHeight < 64
          if (follow.current) setUnread(false)
        }}
      >
        <div className="reading">
          {!messages.length && (
            <div className="blank">
              <MessagesSquare />
              <h2>С чего начнём?</h2>
              <p className="muted">Напишите первый вопрос для агентов.</p>
            </div>
          )}
          {messages.map((m, i) => {
            const before = messages[i - 1]
            const run =
              m.cycle === d.cycle &&
              m.agent &&
              d.runs?.find((item) => item.agent === m.agent && item.roundNumber === m.roundNumber)
            const elapsed =
              run && run.finishedAt ? duration(run.startedAt, Date.parse(run.finishedAt)) : undefined
            const newRound =
              m.roundNumber > 0 && (before?.roundNumber !== m.roundNumber || before?.cycle !== m.cycle)
            return (
              <div key={m.id}>
                {newRound && (
                  <div className="divider">
                    {m.cycle > 1 ? 'Цикл ' + m.cycle + ' · ' : ''}Раунд {m.roundNumber}
                  </div>
                )}
                <Entry message={m} elapsed={elapsed} />
              </div>
            )
          })}
          {d.status === 'IN_PROGRESS' && pending.length > 0 && (
            <div className="working" role="status">
              <LoaderCircle className="spin" size={17} />
              {pending.length === 1 ? agentNames[pending[0]] + ' готовит ответ' : 'Агенты готовят ответы'} ·
              Раунд {d.roundNumber}
            </div>
          )}
        </div>
      </div>
      {unread && (
        <button
          className="unread"
          onClick={() => {
            scroll.current!.scrollTop = scroll.current!.scrollHeight
            setUnread(false)
          }}
        >
          К последним сообщениям ↓
        </button>
      )}
    </div>
  )
}

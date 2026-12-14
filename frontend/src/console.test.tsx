// @vitest-environment jsdom
import { afterEach, expect, it, vi } from 'vitest'
import { act, cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ConfigForm, AppliedSkills } from './AgentConfig'
import { AgentHealth, AgentProgress } from './AgentStatus'
import { DiscussionRoom } from './Discussion'
import { api, type Client, type Discussion, type Message } from './api'
import { CreateDiscussion, DecisionForm } from './Controls'
import { Timeline } from './Timeline'

afterEach(() => {
  cleanup()
  sessionStorage.clear()
  vi.unstubAllGlobals()
})

const d: Discussion = {
  id: 1,
  projectId: 2,
  title: 'Тема',
  agents: ['CLAUDE', 'CODEX'],
  maxRounds: 3,
  roundNumber: 3,
  cycle: 1,
  version: 5,
  status: 'WAITING_FOR_DECISION',
  consensus: false,
  createdAt: '2026-12-13',
  updatedAt: '2026-12-13',
}

it('отличает ошибку завершения встречи от недоступности сервера', async () => {
  const fetch = vi.fn()
    .mockResolvedValueOnce(Response.json({ detail: 'internal error' }, { status: 500 }))
    .mockResolvedValueOnce(new Response(null, { status: 503 }))
  vi.stubGlobal('fetch', fetch)
  const client = api('token', vi.fn())
  await expect(client.action(52, 'cancel')).rejects.toMatchObject({
    status: 500,
    message: 'Ошибка при обработке запроса на сервере (HTTP 500).',
  })
  await expect(client.action(52, 'cancel')).rejects.toMatchObject({
    status: 503,
    message: 'Сервер временно недоступен (HTTP 503).',
  })
})

it('сохраняет вопрос после повторного входа, создание не запускает агентов', async () => {
  const u = userEvent.setup()
  const save = vi.fn().mockResolvedValue(true)
  const form = (
    <CreateDiscussion
      project={{ id: 2, name: 'Test', projectPath: '.' }}
      draft="user2.new"
      save={save}
      busy={false}
    />
  )
  const view = render(form)
  await u.type(screen.getByLabelText('Тема'), 'Storage')
  await u.type(screen.getByLabelText('Первый вопрос'), 'What database?')
  view.unmount()
  render(form)
  expect(screen.getByDisplayValue('What database?')).toBeTruthy()
  await u.click(screen.getByRole('button', { name: 'Codex' }))
  await u.click(screen.getByRole('button', { name: 'Создать обсуждение' }))
  expect(save).toHaveBeenCalledExactlyOnceWith({
    projectId: 2,
    title: 'Storage',
    firstMessage: 'What database?',
    agents: ['CLAUDE'],
    maxRounds: 1,
  })
  expect(sessionStorage.getItem('user2.new.question')).toBeNull()
})

it('блокирует решение при изменении версии во время редактирования', async () => {
  const u = userEvent.setup()
  const save = vi.fn().mockResolvedValue(true)
  const props = { save, draft: 'decision', busy: false }
  const view = render(<DecisionForm discussion={d} {...props} />)
  await u.type(screen.getByLabelText('Итоговое решение'), 'PostgreSQL')
  view.rerender(<DecisionForm discussion={{ ...d, version: 6 }} {...props} />)
  await u.click(screen.getByRole('button', { name: 'Утвердить решение' }))
  expect(save).not.toHaveBeenCalled()
  expect(screen.getByText(/Обсуждение изменилось/)).toBeTruthy()
})

it('отображает возражения, код и не загружает внешние изображения из ответа', () => {
  const base: Message = {
    id: 1,
    agent: 'CLAUDE',
    authorType: 'AGENT',
    roundNumber: 1,
    cycle: 1,
    text: '![pixel](https://example.org/tracker)\n\n```sql\nSELECT 1;\n```',
    createdAt: '2026-12-13',
  }
  const second = {
    ...base,
    id: 2,
    roundNumber: 3,
    text: JSON.stringify({
      position: 'AGREE',
      summary: 'PostgreSQL',
      risks: [],
      objections: ['Race condition'],
    }),
  }
  const { container } = render(<Timeline messages={[base, second]} d={d} />)
  expect(screen.getByText('Есть возражения')).toBeTruthy()
  expect(container.querySelector('img')).toBeNull()
  expect(container.querySelector('pre code')?.textContent).toContain('SELECT 1;')
})

it('загружает все страницы обсуждений без дублей и передаёт JWT в заголовке', async () => {
  const fetch = vi
    .fn()
    .mockResolvedValueOnce(Response.json({ content: [{ id: 3 }, { id: 2 }], totalPages: 2 }))
    .mockResolvedValueOnce(Response.json({ content: [{ id: 2 }, { id: 1 }], totalPages: 2 }))
  vi.stubGlobal('fetch', fetch)
  const values = await api('my-token', vi.fn()).discussions(2, new AbortController().signal)
  expect(values.map((d) => d.id)).toEqual([3, 2, 1])
  expect(fetch.mock.calls[1][0]).toBe('/api/v1/discussions?projectId=2&page=1&size=100')
  expect(fetch.mock.calls[1][1].headers.get('Authorization')).toBe('Bearer my-token')
})

it('отличает истечение сессии от неверного пароля', async () => {
  const expired = vi.fn()
  vi.stubGlobal('fetch', async () => new Response(null, { status: 401 }))
  await expect(api('', expired).login('admin', 'wrong')).rejects.toMatchObject({ status: 401 })
  expect(expired).not.toHaveBeenCalled()
  await expect(api('old', expired).me(new AbortController().signal)).rejects.toMatchObject({ status: 401 })
  expect(expired).toHaveBeenCalledOnce()
})

it('показывает голос в Markdown и сохраняет блокирующие возражения', () => {
  const message: Message = {
    id: 2,
    agent: 'CLAUDE',
    authorType: 'AGENT',
    roundNumber: 3,
    cycle: 1,
    createdAt: d.createdAt,
    text: '```json\n{"position":"AGREE","proposalVersion":1,"summary":"Резюме","objections":[],"risks":["Риск"]}\n```',
  }
  const view = render(<Timeline messages={[message]} d={d} />)
  expect(screen.getByText('Согласен с предложением')).toBeTruthy()
  view.rerender(
    <Timeline messages={[{ ...message, text: message.text.replace('[]', '["Блокер"]') }]} d={d} />,
  )
  expect(screen.getByText('Есть возражения')).toBeTruthy()
  expect(screen.getByText(/Блокер/)).toBeTruthy()
})

it('обновляет время работающего агента и оставляет время готового ответа', () => {
  vi.useFakeTimers()
  try {
    vi.setSystemTime(new Date('2026-12-13T00:01:00Z'))
    const running: Discussion = {
      ...d,
      status: 'IN_PROGRESS',
      runs: [
        {
          agent: 'CODEX',
          roundNumber: 3,
          startedAt: '2026-12-13T00:00:00Z',
          finishedAt: '2026-12-13T00:00:33Z',
          error: null,
        },
        { agent: 'CLAUDE', roundNumber: 3, startedAt: '2026-12-13T00:00:00Z', finishedAt: null, error: null },
      ],
    }
    render(<AgentProgress d={running} messages={[]} />)
    expect(screen.getByText('01:00')).toBeTruthy()
    act(() => vi.advanceTimersByTime(2000))
    expect(screen.getByText('01:02')).toBeTruthy()
    expect(screen.getByText('00:33')).toBeTruthy()
  } finally {
    vi.useRealTimers()
  }
})

it('предлагает повторить запрос только к участнику без ответа', async () => {
  const u = userEvent.setup()
  const action = vi.fn()
  const message: Message = {
    id: 1,
    authorType: 'AGENT',
    agent: 'CODEX',
    roundNumber: 3,
    cycle: 1,
    createdAt: d.createdAt,
    text: 'ответ',
  }
  const detail = {
    discussion: {
      ...d,
      runs: [
        {
          agent: 'CLAUDE' as const,
          roundNumber: 3,
          startedAt: d.createdAt,
          finishedAt: d.createdAt,
          error: 'Истекло время ожидания CLI.',
        },
      ],
    },
    messages: [message],
    decisions: [],
  }
  render(
    <DiscussionRoom
      detail={detail}
      client={{ action } as unknown as Client}
      run={async (fn) => {
        await fn()
        return true
      }}
      panel={false}
      busy={false}
      togglePanel={vi.fn()}
      draft="room"
    />,
  )
  expect(screen.getByTitle('Истекло время ожидания CLI.')).toBeTruthy()
  await u.click(screen.getByRole('button', { name: /Повторить · Claude Code/ }))
  expect(action).toHaveBeenCalledExactlyOnceWith(1, 'resume')
})

it('показывает причину ошибки входа и повторно проверяет агентов', async () => {
  const u = userEvent.setup()
  const client = new QueryClient()
  const agentStatus = vi
    .fn()
    .mockResolvedValueOnce([
      { agent: 'CODEX', ready: true, detail: 'Вход через ChatGPT подтверждён' },
      { agent: 'CLAUDE', ready: false, detail: 'Выполните claude auth login' },
    ])
    .mockResolvedValue([
      { agent: 'CODEX', ready: true, detail: 'Вход через ChatGPT подтверждён' },
      { agent: 'CLAUDE', ready: true, detail: 'Вход через Claude.ai подтверждён' },
    ])
  const show = HTMLDialogElement.prototype.showModal
  const close = HTMLDialogElement.prototype.close
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true
  }
  HTMLDialogElement.prototype.close = function () {
    this.open = false
  }
  try {
    const view = render(
      <QueryClientProvider client={client}>
        <AgentHealth client={{ agentStatus } as unknown as Client} />
      </QueryClientProvider>,
    )
    await u.click(screen.getByRole('button', { name: 'Статус агентов' }))
    expect(await screen.findByText('Выполните claude auth login')).toBeTruthy()
    await u.click(screen.getByRole('button', { name: 'Проверить снова' }))
    expect(await screen.findByText('Вход через Claude.ai подтверждён')).toBeTruthy()
    expect(agentStatus).toHaveBeenCalledTimes(2)
    view.unmount()
  } finally {
    client.clear()
    HTMLDialogElement.prototype.showModal = show
    HTMLDialogElement.prototype.close = close
  }
})

it('подбирает стек и позволяет сохранить ручной список навыков для проекта', async () => {
  const user = userEvent.setup()
  const save = vi.fn()
  const settings = {
    enabled: true,
    globalRules: true,
    projectRules: true,
    autoSkills: true,
    detectStack: true,
    manualSkills: [],
  }
  const config = {
    settings,
    serverEnabled: true,
    globalAvailable: true,
    projectFiles: ['AGENTS.md'],
    stack: { JVM: 'jvm-spring-engineering' },
    availableSkills: ['debugging', 'jvm-spring-engineering'],
  }
  render(<ConfigForm config={config} busy={false} save={save} />)
  expect(screen.getByText('JVM')).toBeTruthy()
  expect(screen.getByText('jvm-spring-engineering')).toBeTruthy()
  await user.click(screen.getByLabelText('Подбирать навыки автоматически'))
  await user.type(screen.getByLabelText('Поиск навыков'), 'debug')
  expect(screen.queryByText('jvm-spring-engineering')).toBeNull()
  await user.click(screen.getByLabelText('debugging'))
  await user.click(screen.getByLabelText('Общие правила'))
  await user.click(screen.getByRole('button', { name: 'Сохранить настройки' }))
  expect(save).toHaveBeenCalledExactlyOnceWith({
    ...settings,
    globalRules: false,
    autoSkills: false,
    manualSkills: ['debugging'],
  })
})

it('выводит навыки для каждого участника только за текущий раунд', () => {
  const run = {
    agent: 'CODEX' as const,
    roundNumber: 3,
    startedAt: d.createdAt,
    finishedAt: null,
    error: null,
    skills: ['debugging'],
  }
  render(
    <AppliedSkills
      discussion={{
        ...d,
        runs: [
          run,
          { ...run, agent: 'CLAUDE', skills: ['engineering-review'] },
          { ...run, roundNumber: 2, skills: ['testing'] },
        ],
      }}
    />,
  )
  expect(screen.getByText('debugging')).toBeTruthy()
  expect(screen.getByText('engineering-review')).toBeTruthy()
  expect(screen.queryByText('testing')).toBeNull()
})

it('при отсутствии каталога позволяет отключить интеграцию', async () => {
  const user = userEvent.setup()
  const save = vi.fn()
  const settings = {
    enabled: true,
    globalRules: true,
    projectRules: false,
    autoSkills: false,
    detectStack: false,
    manualSkills: ['removed'],
  }
  const config = {
    settings,
    serverEnabled: true,
    globalAvailable: false,
    projectFiles: [],
    stack: {},
    availableSkills: [],
  }
  render(<ConfigForm config={config} busy={false} save={save} />)
  expect(screen.getByText(/Каталог навыков недоступен/)).toBeTruthy()
  await user.click(screen.getByLabelText('Подключить agent-config'))
  await user.click(screen.getByRole('button', { name: 'Сохранить настройки' }))
  expect(save).toHaveBeenCalledExactlyOnceWith({ ...settings, enabled: false, manualSkills: [] })
})

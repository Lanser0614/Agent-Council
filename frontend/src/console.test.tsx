// @vitest-environment jsdom
import { afterEach, expect, it, vi } from 'vitest'
import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { api, type Discussion, type Message } from './api'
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

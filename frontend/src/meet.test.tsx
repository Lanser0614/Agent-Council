// @vitest-environment jsdom
import { afterEach, expect, it, vi } from 'vitest'
import { act, cleanup, render, renderHook, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { type Agent, type Client, type Message, type Detail } from './api'
import { MeetRoom, minutes } from './MeetRoom'
import { useMeetVoice, spokenText } from './meetVoice'
import { pcm16 } from './whisper'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
  sessionStorage.clear()
})
function answer(id: number, agent: Agent, text: string): Message {
  return {
    id,
    agent,
    text,
    authorType: 'AGENT',
    cycle: 1,
    roundNumber: agent === 'CODEX' ? 1 : 2,
    createdAt: '2026-12-14',
  }
}
const codex = answer(2, 'CODEX', 'Первый ответ.')
const claude = answer(3, 'CLAUDE', 'Комментарий.')
function synth() {
  const speak = vi.fn()
  const cancel = vi.fn()
  vi.stubGlobal('speechSynthesis', {
    speak,
    cancel,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
    getVoices: () => [
      { lang: 'ru-RU', voiceURI: 'cloud', localService: false },
      { lang: 'ru-RU', voiceURI: 'local', localService: true },
    ],
  })
  vi.stubGlobal(
    'SpeechSynthesisUtterance',
    class {
      constructor(public text: string) {}
    },
  )
  return { speak, cancel }
}
it('озвучивает только новые реплики, по очереди и разными тембрами', () => {
  const { speak, cancel } = synth()
  const { result, rerender } = renderHook((messages: Message[]) => useMeetVoice(messages, false), {
    initialProps: [answer(1, 'CLAUDE', 'Старый ответ')],
  })
  expect(speak).not.toHaveBeenCalled()
  rerender([codex, claude])
  expect(speak).toHaveBeenCalledTimes(1)
  const first = speak.mock.calls[0][0]
  expect(first.text).toBe(codex.text)
  expect(first.voice.voiceURI).toBe('local')
  act(() => first.onend())
  expect(speak.mock.calls[1][0].pitch).not.toBe(first.pitch)
  expect(result.current.current.agent).toBe('CLAUDE')
  act(() => result.current.stop())
  expect(cancel).toHaveBeenCalled()
  expect(result.current.current).toBeUndefined()
  act(() => result.current.toggle('CODEX'))
  rerender([codex, claude, answer(4, 'CODEX', 'Muted')])
  expect(speak).toHaveBeenCalledTimes(2)
})
it('требует разрешения на сетевую диктовку и позволяет проверить текст', () => {
  const accept = vi.fn()
  const start = vi.fn()
  let mic: { onresult: (e: unknown) => void }
  vi.stubGlobal(
    'SpeechRecognition',
    class {
      constructor() {
        mic = this
      }
      start = start
      abort = vi.fn()
      onresult = vi.fn()
    },
  )
  const { result } = renderHook(() => useMeetVoice([], false))
  act(() => result.current.dictate(accept))
  expect(start).not.toHaveBeenCalled()
  act(() => result.current.setAllowRemote(true))
  act(() => result.current.dictate(accept))
  expect(start).toHaveBeenCalledOnce()
  act(() => mic.onresult({ results: [{ 0: { transcript: 'Вопрос' }, isFinal: true }] }))
  expect(accept).toHaveBeenCalledWith('Вопрос')
  expect(result.current.listening).toBe(false)
})
it('убирает блоки кода из речи и кодирует моно PCM', () => {
  expect(spokenText('Ответ **здесь** ```js\nalert(1)\n```')).not.toContain('alert')
  expect(pcm16(new Float32Array(16000)).size).toBe(32000)
})
const detail: Detail = {
  discussion: {
    meet: true,
    id: 7,
    title: 'Сервис',
    projectId: 4,
    agents: ['CODEX', 'CLAUDE'],
    maxRounds: 2,
    roundNumber: 2,
    cycle: 1,
    version: 4,
    consensus: false,
    status: 'WAITING_FOR_DECISION',
    createdAt: '2026-12-14',
    updatedAt: '2026-12-14',
  },
  messages: [codex, claude],
  decisions: [],
}
it('отправляет новую реплику в Meet и не утверждает решение автоматически', async () => {
  const u = userEvent.setup()
  const turn = vi.fn()
  const client = { turn, voiceStatus: async () => ({ whisper: false }) } as unknown as Client
  render(
    <QueryClientProvider client={new QueryClient()}>
      <MeetRoom
        detail={detail}
        client={client}
        busy={false}
        panel={true}
        run={async (fn) => {
          await fn()
          return true
        }}
        draft="m"
        togglePanel={vi.fn()}
      />
    </QueryClientProvider>,
  )
  await u.type(screen.getByLabelText('Вопрос участникам'), 'Какой риск?{Enter}')
  expect(turn).toHaveBeenCalledExactlyOnceWith(7, 1, 'Какой риск?')
  expect(minutes(detail)).toContain('Решение не утверждено')
  expect(minutes(detail)).toContain(claude.text)
})

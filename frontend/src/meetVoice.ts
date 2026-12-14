import { useEffect, useRef, useState } from 'react'
import type { Agent, Message } from './api'

interface Recognition {
  lang: string
  processLocally?: boolean
  interimResults: boolean
  onresult: (event: { results: ArrayLike<{ isFinal: boolean; 0: { transcript: string } }> }) => void
  onerror: (event: { error: string }) => void
  onend: () => void
  start(): void
  stop(): void
  abort(): void
}
type Recognizer = new () => Recognition
const browser = window as Window & { SpeechRecognition?: Recognizer; webkitSpeechRecognition?: Recognizer }

export function spokenText(text: string) {
  return text
    .replace(/```[\s\S]*?```/g, ' Фрагмент кода в стенограмме. ')
    .replace(/\[([^\]]+)\]\([^)]+\)/g, '$1')
    .replace(/https?:\/\/\S+/g, 'ссылка')
    .replace(/[*_#`>]/g, '')
    .replace(/\s+/g, ' ')
    .trim()
}

export function useMeetVoice(messages: Message[], closed: boolean, recording = false) {
  const [queue, setQueue] = useState<Message[]>([])
  const [muted, setMuted] = useState<Record<Agent, boolean>>({ CODEX: false, CLAUDE: false })
  const [voices, setVoices] = useState<SpeechSynthesisVoice[]>([])
  const [choices, setChoices] = useState<Record<Agent, string>>({ CODEX: '', CLAUDE: '' })
  const [error, setError] = useState('')
  const [interim, setInterim] = useState('')
  const [listening, setListening] = useState(false)
  const [allowRemote, setAllowRemote] = useState(false)
  const last = useRef(messages.at(-1)?.id ?? 0)
  const recognition = useRef<Recognition | null>(null)
  const engine = window.speechSynthesis
  const current = queue[0]
  const Recognize = browser.SpeechRecognition ?? browser.webkitSpeechRecognition

  useEffect(() => {
    if (!engine) return
    function refresh() {
      setVoices(engine.getVoices().filter((v) => v.localService && /^ru[-_]/i.test(v.lang)))
    }
    refresh()
    engine.addEventListener('voiceschanged', refresh)
    return () => engine.removeEventListener('voiceschanged', refresh)
  }, [engine])

  useEffect(() => {
    const incoming = messages.filter((m) => m.id > last.current)
    if (!incoming.length) return
    last.current = incoming.at(-1)!.id
    if (closed || listening || recording || !engine) return
    const after = incoming.map((m) => m.authorType).lastIndexOf('USER')
    const replies = incoming.slice(after + 1).filter((m) => m.agent && !muted[m.agent])
    if (replies.length || after >= 0) setQueue((q) => (after >= 0 ? replies : [...q, ...replies]))
  }, [messages, closed, listening, recording, muted, engine])

  useEffect(() => {
    if (!engine || !current?.agent || listening || recording) return
    const agent = current.agent
    const voice =
      voices.find((v) => v.voiceURI === choices[agent]) ?? voices[agent === 'CODEX' ? 0 : 1] ?? voices[0]
    if (!voice) {
      setError('Не найден локальный русский голос. Установите голос в системе или читайте стенограмму.')
      setQueue([])
      return
    }
    const phrases = spokenText(current.text).match(/.{1,170}(?:[.!?](?=\s|$)|\s|$)|.{1,170}/gu) ?? []
    let cancelled = false
    function play() {
      if (cancelled) return
      const phrase = phrases.shift()
      if (!phrase) {
        setQueue((q) => q.slice(1))
        return
      }
      const speech = new SpeechSynthesisUtterance(phrase)
      speech.lang = voice.lang
      speech.voice = voice
      speech.pitch = agent === 'CODEX' ? 0.84 : 1.12
      speech.rate = agent === 'CODEX' ? 1.03 : 0.97
      speech.onend = play
      speech.onerror = () => {
        if (cancelled) return
        setError('Озвучка недоступна. Нажмите на динамик у реплики, чтобы повторить.')
        setQueue([])
      }
      engine.speak(speech)
    }
    play()
    return () => {
      cancelled = true
      engine.cancel()
    }
  }, [engine, current, voices, choices, listening, recording])

  function stop() {
    setQueue([])
    const mic = recognition.current
    recognition.current = null
    mic?.abort()
    setListening(false)
    setInterim('')
  }
  useEffect(
    () => () => {
      const mic = recognition.current
      recognition.current = null
      mic?.abort()
    },
    [],
  )
  useEffect(() => {
    if (closed) stop()
  }, [closed])

  function dictate(accept: (text: string) => void) {
    if (recognition.current) {
      recognition.current.stop()
      return
    }
    if (!Recognize) {
      setError('Распознавание недоступно. Используйте системную диктовку в поле сообщения.')
      return
    }
    setError('')
    setQueue([])
    const mic = new Recognize()
    if (!allowRemote && !('processLocally' in mic)) {
      setError(
        'Локальная диктовка недоступна. Используйте системную диктовку или разрешите сервис браузера в настройках звука.',
      )
      return
    }
    mic.lang = 'ru-RU'
    if ('processLocally' in mic) mic.processLocally = !allowRemote
    mic.interimResults = true
    recognition.current = mic
    mic.onresult = (e) => {
      if (mic !== recognition.current) return
      const results = Array.from(e.results)
      const text = results
        .map((r) => r[0].transcript)
        .join(' ')
        .trim()
      if (results.every((r) => r.isFinal) && text) {
        stop()
        accept(text)
      } else setInterim(text)
    }
    mic.onerror = (e) => {
      if (mic !== recognition.current) return
      setError(
        e.error === 'not-allowed'
          ? 'Нет доступа к микрофону. Проверьте разрешения браузера.'
          : e.error === 'no-speech'
            ? 'Речь не распознана. Попробуйте ещё раз.'
            : 'Распознавание недоступно. Проверьте настройки звука или используйте системную диктовку.',
      )
    }
    mic.onend = () => {
      if (mic !== recognition.current) return
      recognition.current = null
      setListening(false)
      setInterim('')
    }
    try {
      mic.start()
      setListening(true)
    } catch {
      stop()
      setError('Не удалось включить микрофон.')
    }
  }

  function toggle(agent: Agent) {
    if (!muted[agent]) setQueue((q) => q.filter((m) => m.agent !== agent))
    setMuted((m) => ({ ...m, [agent]: !m[agent] }))
  }
  function replay(m: Message) {
    if (!engine || !m.agent || muted[m.agent]) return
    stop()
    setError('')
    setQueue([m])
  }
  return {
    current,
    stop,
    muted,
    toggle,
    replay,
    dictate,
    listening,
    interim,
    voices,
    choices,
    setChoices,
    allowRemote,
    setAllowRemote,
    available: !!engine,
    error,
    clearError: () => setError(''),
  }
}

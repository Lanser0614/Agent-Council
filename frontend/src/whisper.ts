import { useEffect, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import type { Client } from './api'

export function pcm16(samples: Float32Array) {
  const data = new DataView(new ArrayBuffer(samples.length * 2))
  samples.forEach((value, i) =>
    data.setInt16(i * 2, Math.round(Math.min(1, Math.max(-1, value)) * 32767), true),
  )
  return new Blob([data.buffer], { type: 'application/octet-stream' })
}

async function decode(recording: Blob) {
  const buffer = await new OfflineAudioContext(1, 1, 16000).decodeAudioData(await recording.arrayBuffer())
  return pcm16(buffer.getChannelData(0).subarray(0, 60 * 16000))
}

export function useWhisper(client: Client) {
  const status = useQuery({
    queryKey: ['whisper'],
    queryFn: ({ signal }) => client.voiceStatus(signal),
    retry: false,
  })
  const [phase, setPhase] = useState<'idle' | 'starting' | 'listening' | 'decoding'>('idle')
  const [error, setError] = useState('')
  const task = useRef<AbortController | null>(null)
  const recorder = useRef<MediaRecorder | null>(null)
  function abort() {
    task.current?.abort()
    task.current = null
    setPhase('idle')
  }
  useEffect(
    () => () => {
      const active = task.current
      task.current = null
      active?.abort()
    },
    [],
  )
  async function dictate(accept: (text: string) => void) {
    if (phase === 'listening') {
      if (recorder.current?.state === 'recording') recorder.current.stop()
      return
    }
    if (task.current) return
    const job = new AbortController()
    task.current = job
    setPhase('starting')
    setError('')
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        audio: { channelCount: 1, echoCancellation: true },
      })
      const release = () => stream.getTracks().forEach((track) => track.stop())
      if (job.signal.aborted) {
        release()
        return
      }
      let clip: Blob
      try {
        const mic = new MediaRecorder(stream)
        recorder.current = mic
        clip = await new Promise<Blob>((resolve, reject) => {
          const chunks: Blob[] = []
          mic.ondataavailable = (e) => chunks.push(e.data)
          mic.onerror = () => reject(new Error('Ошибка записи'))
          mic.start()
          setPhase('listening')
          const timer = window.setTimeout(() => {
            if (mic.state === 'recording') mic.stop()
          }, 60000)
          mic.onstop = () => {
            clearTimeout(timer)
            resolve(new Blob(chunks, { type: mic.mimeType }))
          }
          job.signal.addEventListener(
            'abort',
            () => {
              clearTimeout(timer)
              if (mic.state === 'recording') mic.stop()
              release()
            },
            { once: true },
          )
        })
      } finally {
        release()
      }
      if (job.signal.aborted) return
      setPhase('decoding')
      const result = await client.transcribe(await decode(clip), job.signal)
      if (!job.signal.aborted) accept(result.text)
    } catch (e) {
      if (!job.signal.aborted)
        setError(
          e instanceof Error && 'status' in e
            ? e.message
            : 'Проверьте доступ к микрофону и возможность записи в браузере.',
        )
    } finally {
      if (task.current === job) {
        task.current = null
        setPhase('idle')
      }
    }
  }
  return { enabled: !!status.data?.whisper, phase, error, abort, dictate, clearError: () => setError('') }
}

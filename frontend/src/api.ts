export type Agent = 'CLAUDE' | 'CODEX'
export type Status =
  | 'OPEN'
  | 'IN_PROGRESS'
  | 'WAITING_FOR_DECISION'
  | 'RESOLVED'
  | 'CANCELLED'
  | 'PAUSED'
  | 'FAILED'
  | 'REJECTED'
  | 'ENDED'
export type Outcome = 'APPROVE' | 'REJECT' | 'REVISE'
export type Action = 'start' | 'resume' | 'cancel' | 'pause'
export interface User {
  id: number
  username: string
}
export interface Project {
  id: number
  name: string
  projectPath: string
}
export interface AgentSettings {
  enabled: boolean
  globalRules: boolean
  projectRules: boolean
  detectStack: boolean
  autoSkills: boolean
  manualSkills: string[]
}
export interface AgentConfig {
  settings: AgentSettings
  serverEnabled: boolean
  globalAvailable: boolean
  projectFiles: string[]
  stack: Record<string, string>
  availableSkills: string[]
}
export interface AgentStatus {
  agent: Agent
  ready: boolean
  detail: string
}
export interface AgentRun {
  skills?: string[] | null
  roundNumber: number
  agent: Agent
  startedAt: string
  finishedAt: string | null
  error: string | null
}
export interface Discussion {
  meet?: boolean
  runs?: AgentRun[]
  id: number
  projectId: number
  title: string
  agents: Agent[]
  status: Status
  roundNumber: number
  maxRounds: number
  consensus: boolean
  cycle: number
  version: number
  updatedAt: string
  createdAt: string
}
export interface Message {
  id: number
  text: string
  authorType: 'USER' | 'AGENT' | 'SYSTEM'
  agent: Agent | null
  roundNumber: number
  cycle: number
  createdAt: string
}
export function currentRun(d: Discussion, agent: Agent) {
  return d.runs?.find((run) => run.agent === agent && run.roundNumber === d.roundNumber)
}

export function hasAnswer(d: Discussion, messages: Message[], agent: Agent) {
  const run = currentRun(d, agent)
  if (run) return !!run.finishedAt && !run.error
  // Old discussions have messages but no execution timings.
  return messages.some(
    (m) =>
      m.authorType === 'AGENT' && m.agent === agent && m.cycle === d.cycle && m.roundNumber === d.roundNumber,
  )
}

export interface Decision {
  id: number
  outcome: Outcome
  summary: string
  cycle: number
  alternatives?: string
  risks?: string
  createdAt: string
}
export type DecisionInput = Pick<Decision, 'outcome' | 'summary' | 'risks' | 'alternatives'> & {
  version: number
}
export type NewDiscussion = Pick<Discussion, 'title' | 'agents' | 'projectId' | 'maxRounds'> & {
  meet?: boolean
  firstMessage?: string
}
interface Page<T> {
  content: T[]
  totalPages: number
}
export const statuses: Record<Status, string> = {
  OPEN: 'Черновик',
  IN_PROGRESS: 'В работе',
  WAITING_FOR_DECISION: 'Ждёт решения',
  RESOLVED: 'Утверждено',
  CANCELLED: 'Отменено',
  PAUSED: 'На паузе',
  FAILED: 'Ошибка',
  REJECTED: 'Отклонено',
  ENDED: 'Встреча завершена',
}
export const agentNames: Record<Agent, string> = { CODEX: 'Codex', CLAUDE: 'Claude Code' }
export const outcomes: Record<Outcome, string> = {
  APPROVE: 'Утверждено',
  REJECT: 'Отклонено',
  REVISE: 'На доработку',
}

export class ApiError extends Error {
  constructor(
    public status: number,
    message: string,
  ) {
    super(message)
  }
}

export function api(token: string, expire: () => void) {
  async function request<T>(url: string, method = 'GET', body?: unknown, signal?: AbortSignal): Promise<T> {
    const headers = new Headers()
    if (token) headers.set('Authorization', 'Bearer ' + token)
    if (body) headers.set('Content-Type', body instanceof Blob ? body.type : 'application/json')
    let response: Response
    try {
      response = await fetch(url, {
        method,
        headers,
        signal,
        body: body instanceof Blob ? body : JSON.stringify(body),
      })
    } catch (e) {
      if (signal?.aborted) throw e
      throw new ApiError(0, 'Нет подключения к серверу. Проверьте соединение.')
    }
    if (!response.ok) {
      if (response.status === 401 && token) expire()
      if (response.status >= 500) {
        const reason = [502, 503, 504].includes(response.status)
          ? 'Сервер временно недоступен'
          : 'Ошибка при обработке запроса на сервере'
        throw new ApiError(response.status, `${reason} (HTTP ${response.status}).`)
      }
      const info = await response.json().catch(() => null)
      const message =
        info?.detail ||
        info?.message ||
        (response.status === 401
          ? 'Проверьте логин и пароль.'
          : response.status === 404
            ? 'Запись не найдена.'
            : 'Не удалось выполнить запрос.')
      throw new ApiError(response.status, message)
    }
    return url.endsWith('.md') ? (response.text() as Promise<T>) : response.json()
  }

  // Stable identity even when a concurrent insert shifts a page boundary.
  async function pages<T extends { id: number }>(url: string, signal: AbortSignal) {
    const rows = new Map<number, T>()
    let page = 0
    let totalPages = 1
    while (page < totalPages) {
      const chunk = await request<Page<T>>(
        url + (url.includes('?') ? '&' : '?') + new URLSearchParams({ page: String(page), size: '100' }),
        'GET',
        undefined,
        signal,
      )
      for (const row of chunk.content) rows.set(row.id, row)
      totalPages = chunk.totalPages
      page++
    }
    return [...rows.values()]
  }

  const projects = '/api/v1/projects'
  const discussions = '/api/v1/discussions'
  const path = (id: number) => discussions + '/' + id
  return {
    login: (username: string, password: string) =>
      request<{ accessToken: string; expiresIn: number }>('/api/auth/login', 'POST', { username, password }),
    me: (signal: AbortSignal) => request<User>('/api/auth/me', 'GET', undefined, signal),
    voiceStatus: (signal: AbortSignal) =>
      request<{ whisper: boolean }>('/api/v1/meet/voice', 'GET', undefined, signal),
    transcribe: (body: Blob, signal: AbortSignal) =>
      request<{ text: string }>('/api/v1/meet/voice', 'POST', body, signal),
    agentStatus: (signal: AbortSignal) =>
      request<AgentStatus[]>('/api/v1/agents/status', 'GET', undefined, signal),
    agentConfig: (id: number, signal: AbortSignal) =>
      request<AgentConfig>(projects + '/' + id + '/agent-config', 'GET', undefined, signal),
    saveAgentConfig: (id: number, settings: AgentSettings) =>
      request<AgentConfig>(projects + '/' + id + '/agent-config', 'PUT', settings),
    projects: (signal: AbortSignal) => pages<Project>(projects, signal),
    createProject: (name: string, projectPath: string) =>
      request<Project>(projects, 'POST', { name, projectPath }),
    discussions: (id: number, signal: AbortSignal) =>
      pages<Discussion>(discussions + '?projectId=' + id, signal),
    createDiscussion: (input: NewDiscussion) => request<Discussion>(discussions, 'POST', input),
    async detail(id: number, signal: AbortSignal) {
      const [discussion, messages, decisions] = await Promise.all([
        request<Discussion>(path(id), 'GET', undefined, signal),
        pages<Message>(path(id) + '/messages', signal),
        request<Decision[]>(path(id) + '/decisions', 'GET', undefined, signal),
      ])
      return { discussion, messages, decisions }
    },
    turn: (id: number, cycle: number, text: string) =>
      request<Discussion>(path(id) + '/meet/turn', 'POST', { cycle, text }),
    send: (id: number, text: string) => request<Message>(path(id) + '/messages', 'POST', { text }),
    action: (id: number, action: Action) => request<Discussion>(path(id) + '/' + action, 'POST'),
    participants: (id: number, agents: Agent[]) =>
      request<Discussion>(path(id) + '/participants', 'PUT', { agents }),
    decide: (id: number, input: DecisionInput) => request<Decision>(path(id) + '/decisions', 'POST', input),
    adr: (id: number) => request<string>(path(id) + '/adr.md'),
  }
}
export type Client = ReturnType<typeof api>
export type Detail = Awaited<ReturnType<Client['detail']>>

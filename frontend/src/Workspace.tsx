import { useEffect, useRef, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import {
  Check,
  ChevronDown,
  ChevronRight,
  FolderGit2,
  FolderPlus,
  LoaderCircle,
  LogOut,
  Menu,
  MessageSquare,
  PanelRight,
  Plus,
  RefreshCw,
  Search,
  X,
  CircleAlert,
  SquarePen,
  AudioLines,
  SlidersHorizontal,
} from 'lucide-react'
import { ApiError, statuses, type Client, type User } from './api'
import { CreateDiscussion, Modal, ProjectForm } from './Controls'
import { AgentConfigDialog } from './AgentConfig'
import { AgentHealth } from './AgentStatus'
import { MeetRoom, CreateMeet } from './MeetRoom'
import { DiscussionRoom } from './Discussion'
import { ErrorContext, useLive } from './live'

interface Props {
  client: Client
  user: User
  token: string
  logout: () => void
}

function selection(key: string) {
  const raw = sessionStorage.getItem(key)
  return raw === null ? undefined : Number(raw)
}

export function Workspace({ client, user, token, logout }: Props) {
  const scope = 'council.' + user.id
  const queries = useQueryClient()
  const connected = useLive(token)
  const [projectId, setProjectId] = useState(() => selection(scope + '.project'))
  const [discussionId, setDiscussionId] = useState(() => selection(scope + '.discussion'))
  const [search, setSearch] = useState('')
  const [menu, setMenu] = useState(false)
  const [nav, setNav] = useState(false)
  const [panel, setPanel] = useState(() => window.innerWidth >= 1100)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [configure, setConfigure] = useState(false)
  const [newMeet, setNewMeet] = useState(false)
  const [newProject, setNewProject] = useState(false)
  const searchBox = useRef<HTMLInputElement>(null)
  const picker = useRef<HTMLDivElement>(null)

  const projects = useQuery({ queryKey: ['projects'], queryFn: ({ signal }) => client.projects(signal) })
  const project = projects.data?.find((p) => p.id === projectId) ?? projects.data?.[0]
  const list = useQuery({
    queryKey: ['discussions', project?.id],
    enabled: !!project,
    queryFn: ({ signal }) => client.discussions(project!.id, signal),
    refetchInterval: connected ? false : 15000,
  })
  const selected =
    discussionId === 0 ? undefined : (list.data?.find((d) => d.id === discussionId) ?? list.data?.[0])
  const detail = useQuery({
    queryKey: ['detail', selected?.id],
    enabled: !!selected,
    queryFn: ({ signal }) => client.detail(selected!.id, signal),
    refetchInterval: (query) =>
      query.state.data?.discussion.status === 'IN_PROGRESS'
        ? connected
          ? 12000
          : 3000
        : connected
          ? false
          : 15000,
  })
  const filtered = list.data?.filter((d) => d.title.toLowerCase().includes(search.trim().toLowerCase()))
  const isNew = project && !selected && list.isSuccess
  const fetchError = projects.error || list.error || detail.error

  useEffect(() => {
    const outside = (e: PointerEvent) => {
      if (!picker.current?.contains(e.target as Node)) setMenu(false)
    }
    const key = (e: KeyboardEvent) => {
      if (document.querySelector('dialog[open]')) return
      if (e.key === 'Escape') {
        setNav(false)
        setMenu(false)
        if (window.innerWidth < 1100) setPanel(false)
      }
      if ((e.metaKey || e.ctrlKey) && e.key === 'k') {
        e.preventDefault()
        setNav(true)
        setMenu(false)
        requestAnimationFrame(() => searchBox.current?.focus())
      }
    }
    const compact = window.matchMedia('(max-width: 1099px)')
    const collapse = () => {
      setPanel(!compact.matches)
      setNav(false)
    }
    compact.addEventListener('change', collapse)
    window.addEventListener('pointerdown', outside)
    window.addEventListener('keydown', key)
    return () => {
      compact.removeEventListener('change', collapse)
      window.removeEventListener('pointerdown', outside)
      window.removeEventListener('keydown', key)
    }
  }, [])

  function choose(id?: number) {
    setDiscussionId(id)
    if (id === undefined) sessionStorage.removeItem(scope + '.discussion')
    else sessionStorage.setItem(scope + '.discussion', String(id))
    setNav(false)
    setMenu(false)
    setError('')
    if (window.innerWidth < 1100) setPanel(false)
  }
  function switchProject(id: number) {
    setProjectId(id)
    sessionStorage.setItem(scope + '.project', String(id))
    choose()
    setSearch('')
  }
  async function refresh() {
    setError('')
    await queries.invalidateQueries()
  }
  async function run(fn: () => Promise<unknown>) {
    if (busy) return false
    setBusy(true)
    setError('')
    try {
      await fn()
      await Promise.all(
        ['projects', 'discussions', 'detail'].map((key) => queries.invalidateQueries({ queryKey: [key] })),
      )
      return true
    } catch (e) {
      setError((e as Error).message)
      if (e instanceof ApiError && (e.status === 409 || e.status === 404)) await queries.invalidateQueries()
      return false
    } finally {
      setBusy(false)
    }
  }
  function addProject() {
    setMenu(false)
    setNav(false)
    setError('')
    setNewProject(true)
  }
  const message = error || fetchError?.message || ''
  return (
    <ErrorContext.Provider value={error}>
      <div className={'workspace' + (nav ? ' nav-open' : '')}>
        {nav && <button aria-label="Закрыть меню" className="veil nav-veil" onClick={() => setNav(false)} />}
        <aside className="sidebar">
          <div className="between">
            <div className="brand">
              <img src="/mark.svg" alt="" />
              Agent Council
            </div>
            <button className="icon mobile" aria-label="Скрыть меню" onClick={() => setNav(false)}>
              <X />
            </button>
          </div>
          <div className="project-picker" ref={picker}>
            <button
              className="project-toggle"
              disabled={busy || projects.isPending}
              onClick={() => (project ? setMenu(!menu) : addProject())}
              aria-expanded={menu}
            >
              <FolderGit2 />
              <span>{project?.name || 'Добавить проект'}</span>
              {project ? <ChevronDown /> : <Plus />}
            </button>
            {menu && (
              <div className="menu">
                <div>
                  {projects.data?.map((p) => (
                    <button key={p.id} title={p.projectPath} onClick={() => switchProject(p.id)}>
                      <span>{p.name}</span>
                      {p.id === project?.id && <Check />}
                    </button>
                  ))}
                </div>
                <button onClick={addProject}>
                  <FolderPlus />
                  Добавить проект
                </button>
              </div>
            )}
          </div>
          {project && (
            <button
              className="configure-project"
              disabled={busy}
              onClick={() => {
                setError('')
                setMenu(false)
                setNav(false)
                setConfigure(true)
              }}
            >
              <SlidersHorizontal /> Настройки агентов
            </button>
          )}
          <button className="primary new" onClick={() => choose(0)} disabled={!project || busy}>
            <SquarePen />
            Новое обсуждение
          </button>
          <button
            className="new meet-launch"
            disabled={!project || busy}
            onClick={() => {
              setNav(false)
              setError('')
              setNewMeet(true)
            }}
          >
            <AudioLines /> Создать Meet
          </button>
          <div className="field search">
            <Search />
            <input
              ref={searchBox}
              aria-label="Поиск обсуждений"
              placeholder="Поиск"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
            />
            {search ? (
              <button className="icon" aria-label="Очистить поиск" onClick={() => setSearch('')}>
                <X />
              </button>
            ) : (
              <kbd>⌘ K</kbd>
            )}
          </div>
          <div className="list-heading">
            Обсуждения<span>{filtered?.length ?? 0}</span>
          </div>
          <nav aria-label="Обсуждения">
            {filtered?.map((d) => (
              <button
                key={d.id}
                aria-current={selected?.id === d.id ? 'page' : undefined}
                disabled={busy}
                onClick={() => choose(d.id)}
                title={d.title + ' · ' + statuses[d.status]}
              >
                {d.meet ? <AudioLines /> : <MessageSquare />}
                <span>{d.title}</span>
                <i className={'dot ' + d.status} aria-label={statuses[d.status]} />
              </button>
            ))}
            {!filtered?.length && !list.isFetching && (
              <p className="hint">{search ? 'Ничего не найдено' : 'Пока нет обсуждений'}</p>
            )}
          </nav>
          <div className="profile">
            <div>{user.username[0]?.toUpperCase()}</div>
            <span>{user.username}</span>
            <button className="icon" title="Выйти" aria-label="Выйти" onClick={logout}>
              <LogOut />
            </button>
          </div>
        </aside>
        <div className="work">
          <header className="topbar">
            <button className="icon mobile" aria-label="Открыть меню" onClick={() => setNav(true)}>
              <Menu />
            </button>
            <div className="crumb">
              {project && (
                <>
                  <FolderGit2 />
                  <span>{project.name}</span>
                  <ChevronRight />
                </>
              )}
              <strong>
                {selected?.meet ? 'Meet' : selected ? 'Обсуждение' : project ? 'Новая тема' : 'Проекты'}
              </strong>
            </div>
            <AgentHealth client={client} />
            <div
              className={'connection' + (connected ? ' online' : '')}
              title={
                connected ? 'WebSocket подключён' : 'Идёт переподключение. Данные обновляются по таймеру.'
              }
            >
              <i />
              <span>{connected ? 'Сервер' : 'Переподключение'}</span>
            </div>
            <button className="icon" aria-label="Обновить" title="Обновить" onClick={refresh}>
              <RefreshCw className={projects.isFetching ? 'spin' : ''} />
            </button>
            {selected && (
              <button
                className="icon"
                aria-label={selected.meet ? 'Стенограмма' : 'Детали обсуждения'}
                aria-pressed={panel}
                title={selected.meet ? 'Стенограмма' : 'Детали обсуждения'}
                onClick={() => setPanel(!panel)}
              >
                <PanelRight />
              </button>
            )}
          </header>
          {message && (
            <div className="notice" role="alert">
              <CircleAlert size={16} />
              {message}
              <button
                className="icon"
                onClick={error ? () => setError('') : refresh}
                aria-label={error ? 'Закрыть ошибку' : 'Повторить'}
              >
                {error ? <X /> : <RefreshCw />}
              </button>
            </div>
          )}
          <div className="work-body">
            {projects.isPending || (project && list.isPending) || (selected && detail.isPending) ? (
              <div className="blank">
                <LoaderCircle className="spin" />
              </div>
            ) : !project && !projects.error ? (
              <main className="blank welcome">
                <div className="folder-art">
                  <FolderGit2 />
                </div>
                <h1>Добавьте первый проект</h1>
                <p className="muted">
                  Подключите локальный Git-репозиторий, чтобы обсудить код с Codex и Claude Code.
                </p>
                <button className="primary" onClick={addProject}>
                  <Plus />
                  Добавить проект
                </button>
              </main>
            ) : isNew && project ? (
              <main className="create-page">
                <CreateDiscussion
                  key={project.id}
                  project={project}
                  draft={scope + '.new.' + project.id}
                  busy={busy}
                  save={(v) =>
                    run(async () => {
                      const created = await client.createDiscussion(v)
                      queries.setQueryData(['discussions', project.id], [created, ...(list.data || [])])
                      setSearch('')
                      choose(created.id)
                    })
                  }
                />
              </main>
            ) : detail.data?.discussion.meet && selected ? (
              <MeetRoom
                key={selected.id}
                detail={detail.data}
                client={client}
                run={run}
                busy={busy}
                panel={panel}
                togglePanel={() => setPanel(!panel)}
                draft={scope + '.meet.' + selected.id}
              />
            ) : detail.data && selected ? (
              <DiscussionRoom
                key={selected.id}
                client={client}
                detail={detail.data}
                run={run}
                busy={busy}
                panel={panel}
                togglePanel={() => setPanel(!panel)}
                draft={scope + '.room.' + selected.id}
              />
            ) : (
              <div className="blank">
                <button onClick={refresh}>Повторить запрос</button>
              </div>
            )}
          </div>
        </div>
        {project && newMeet && (
          <CreateMeet
            busy={busy}
            close={() => {
              setNewMeet(false)
              setError('')
            }}
            save={(title) =>
              run(async () => {
                const created = await client.createDiscussion({
                  projectId: project.id,
                  title,
                  meet: true,
                  agents: ['CODEX', 'CLAUDE'],
                  maxRounds: 2,
                })
                queries.setQueryData(['discussions', project.id], [created, ...(list.data || [])])
                setNewMeet(false)
                setSearch('')
                choose(created.id)
              })
            }
          />
        )}
        {project && configure && (
          <AgentConfigDialog
            key={project.id}
            client={client}
            project={project}
            close={() => setConfigure(false)}
          />
        )}
        {newProject && (
          <Modal
            title="Добавить проект"
            busy={busy}
            close={() => {
              setNewProject(false)
              setError('')
            }}
          >
            <ProjectForm
              busy={busy}
              save={(name, path) =>
                run(async () => {
                  const created = await client.createProject(name, path)
                  queries.setQueryData(['projects'], [created, ...(projects.data || [])])
                  setNewProject(false)
                  switchProject(created.id)
                })
              }
            />
          </Modal>
        )}
      </div>
    </ErrorContext.Provider>
  )
}

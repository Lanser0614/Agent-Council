import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { LoaderCircle } from 'lucide-react'
import {
  agentNames,
  currentRun,
  type AgentConfig,
  type AgentSettings,
  type Client,
  type Discussion,
  type Project,
} from './api'
import { Modal } from './Controls'

export function AgentConfigDialog({
  client,
  project,
  close,
}: {
  client: Client
  project: Project
  close: () => void
}) {
  const cache = useQueryClient()
  const key = ['agent-config', project.id]
  const query = useQuery({
    queryKey: key,
    queryFn: ({ signal }) => client.agentConfig(project.id, signal),
    retry: false,
    refetchOnWindowFocus: false,
    gcTime: 0,
  })
  const save = useMutation({
    mutationFn: (settings: AgentSettings) => client.saveAgentConfig(project.id, settings),
    onSuccess: (data) => {
      cache.setQueryData(key, data)
      close()
    },
  })
  return (
    <Modal title="Настройки агентов" close={close} busy={save.isPending}>
      <div className="config-project">{project.name}</div>
      {query.isPending ? (
        <LoaderCircle className="spin" />
      ) : query.isError ? (
        <>
          <p className="error" role="alert">
            {query.error.message}
          </p>
          <button onClick={() => query.refetch()}>Загрузить снова</button>
        </>
      ) : !query.data.serverEnabled ? (
        <p className="muted">Интеграция с agent-config отключена на сервере.</p>
      ) : (
        <ConfigForm
          config={query.data}
          busy={save.isPending}
          save={save.mutate}
          error={save.error?.message}
        />
      )}
    </Modal>
  )
}

export function ConfigForm({
  config,
  busy,
  save,
  error,
}: {
  config: AgentConfig
  busy: boolean
  save: (settings: AgentSettings) => void
  error?: string
}) {
  const { availableSkills, globalAvailable, projectFiles, stack } = config
  const [form, setForm] = useState(config.settings)
  const [filter, setFilter] = useState('')
  const selected = form.manualSkills.filter((name) => availableSkills.includes(name))
  const detected = Object.keys(stack)
  const suggested = [...new Set(Object.values(stack).filter((name) => availableSkills.includes(name)))]
  const visible = availableSkills.filter((name) => name.includes(filter.trim().toLowerCase()))
  function toggle(
    key: 'enabled' | 'globalRules' | 'projectRules' | 'detectStack' | 'autoSkills',
    label: string,
  ) {
    return (
      <label>
        <input type="checkbox" checked={form[key]} onChange={() => setForm({ ...form, [key]: !form[key] })} />
        {label}
      </label>
    )
  }
  return (
    <form
      className="agent-settings"
      onSubmit={(event) => {
        event.preventDefault()
        if (!busy) save({ ...form, manualSkills: selected })
      }}
    >
      {toggle('enabled', 'Подключить agent-config')}
      {form.enabled && (
        <>
          <div>
            {toggle('globalRules', 'Общие правила')}
            {form.globalRules && (
              <small className={!globalAvailable ? 'warning' : ''}>
                {globalAvailable
                  ? 'AGENTS.md из agent-config'
                  : 'Общие правила не найдены. Проверьте AGENT_CONFIG_PATH.'}
              </small>
            )}
          </div>
          <div>
            {toggle('projectRules', 'Инструкции проекта')}
            {form.projectRules && (
              <small>{projectFiles.join(' · ') || 'В корне проекта нет AGENTS.md или CLAUDE.md'}</small>
            )}
          </div>
          <div>
            {toggle('autoSkills', 'Подбирать навыки автоматически')}
            <small>
              {form.autoSkills
                ? 'Учитываем тему и вопросы пользователя при запуске.'
                : 'Обоим агентам передадим только выбранные навыки.'}
            </small>
          </div>
          {form.autoSkills ? (
            <div>
              {toggle('detectStack', 'Определять стек проекта')}
              {form.detectStack && <small>{detected.join(' · ') || 'Стек не определён'}</small>}
              {form.detectStack && suggested.length > 0 && (
                <div className="skill-tags">
                  {suggested.map((name) => (
                    <span key={name}>{name}</span>
                  ))}
                </div>
              )}
            </div>
          ) : (
            availableSkills.length > 0 && (
              <div>
                <input
                  className="skill-search"
                  type="search"
                  aria-label="Поиск навыков"
                  placeholder="Поиск навыков"
                  value={filter}
                  onChange={(e) => setFilter(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter') e.preventDefault()
                  }}
                />
                <div className="skill-list">
                  {visible.map((name) => (
                    <label key={name}>
                      <input
                        type="checkbox"
                        checked={selected.includes(name)}
                        disabled={selected.length >= 32 && !selected.includes(name)}
                        onChange={(e) =>
                          setForm({
                            ...form,
                            manualSkills: e.target.checked
                              ? [...selected, name]
                              : selected.filter((s) => s !== name),
                          })
                        }
                      />
                      {name}
                    </label>
                  ))}
                  {!visible.length && <small>Навыки не найдены</small>}
                </div>
                <small>
                  Выбрано {selected.length} из {availableSkills.length}
                </small>
              </div>
            )
          )}
          {!availableSkills.length && (
            <p className="warning">Каталог навыков недоступен или пуст. Проверьте AGENT_CONFIG_PATH.</p>
          )}
          {selected.length !== form.manualSkills.length && (
            <p className="warning">Недоступные навыки будут исключены при сохранении.</p>
          )}
        </>
      )}
      <small>
        Изменения применятся при следующем запуске или продолжении обсуждения. Тексты выбранных инструкций
        получат модели участников.
      </small>
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      <button className="primary" disabled={busy}>
        {busy && <LoaderCircle className="spin" />}Сохранить настройки
      </button>
    </form>
  )
}

export function AppliedSkills({ discussion: d }: { discussion: Discussion }) {
  if (!d.roundNumber || !d.agents.some((a) => currentRun(d, a)?.skills != null)) return null
  return (
    <section className="applied-skills">
      <h3>Навыки · Раунд {d.roundNumber}</h3>
      {d.agents.map((agent) => {
        const names = currentRun(d, agent)?.skills
        return (
          <div key={agent}>
            <strong>{agentNames[agent]}</strong>
            {names?.length ? (
              <div className="skill-tags">
                {names.map((name) => (
                  <span key={name}>{name}</span>
                ))}
              </div>
            ) : (
              <small>{names ? 'Без навыков' : 'Нет данных'}</small>
            )}
          </div>
        )
      })}
    </section>
  )
}

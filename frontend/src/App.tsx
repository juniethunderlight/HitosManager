import { useEffect, useRef, useState } from 'react'
import './App.css'

type Campaign = {
  name: string
  characterPoints: number
  maximumValue: number
  skillPoints: number
  drama: number
  selected: boolean
}

type DiceResult = {
  minimum: number
  center: number
  maximum: number
  special: string | null
}

type Character = {
  id: string
  name: string
  characteristics: Record<string, number>
  skills: Record<string, number>
  characteristicAspects: Record<string, string>
  skillAspects: Record<string, string>
  drama: number
  initiative: number
  stamina: number
  resistanceTotal: number
  defense: number
  unawareDefense: number
  cac: number
  dis: number
  characterPoints: number
  skillPoints: number
}

type RollType = 'STAMINA' | 'CHARACTERISTIC' | 'CHARACTERISTIC_AND_SKILL'
type RollRequest = { type: RollType; characteristic?: string; skill?: string }
type RollResponse = {
  characterName: string
  formula: string
  baseValue: number
  dice: DiceResult
  total: number
  message: string
}
type GameEvent = { createdAt: string; message: string }
type TurnParticipant = {
  id: string
  name: string
  initiative: number
  dice: DiceResult | null
}
type TurnState = {
  started: boolean
  round: number
  currentTurn: number
  participants: TurnParticipant[]
}
type ManualInitiativeRequest = { total?: number; dice?: number[] }
type InitiativeDraft = {
  mode: 'dice' | 'total'
  total: string
  dice: [string, string, string]
}
type TurnDialog =
  | { kind: 'setup' }
  | { kind: 'manual'; participant: TurnParticipant }
  | { kind: 'round-end' }
  | null
type AttributeGroup = 'characteristics' | 'skills'

const characteristics = ['Fortaleza', 'Voluntad', 'Reflejos', 'Intelecto']
const skills = [
  'Forma_Fisica',
  'Combate',
  'Interaccion',
  'Percepcion',
  'Subterfugio',
  'Cultura',
  'Profesion',
]
const attributeLabels: Record<string, string> = {
  Forma_Fisica: 'Forma física',
  Interaccion: 'Interacción',
  Percepcion: 'Percepción',
  Profesion: 'Profesión',
}
const campaignLabels: Record<string, string> = {
  TITANS: 'Titanes',
  HEROES: 'Héroes',
  PROTAGONISTS: 'Protagonistas',
  PEOPLE: 'Gente',
}

function sumAttributeValues(attributes: Record<string, number>) {
  return Object.values(attributes).reduce((sum, value) => sum + value, 0)
}

function getErrorMessage(reason: unknown, fallback: string) {
  return reason instanceof Error ? reason.message : fallback
}

function syncDialog(dialog: HTMLDialogElement | null, shouldOpen: boolean) {
  if (shouldOpen && dialog && !dialog.open) dialog.showModal()
  if (!shouldOpen && dialog?.open) dialog.close()
}

function emptyInitiativeDraft(): InitiativeDraft {
  return { mode: 'dice', total: '', dice: ['', '', ''] }
}

function parseInitiativeDraft(draft: InitiativeDraft): ManualInitiativeRequest | undefined {
  if (draft.mode === 'total') {
    if (!draft.total.trim()) return undefined
    const total = Number(draft.total)
    if (!Number.isSafeInteger(total) || total < 0) {
      throw new Error('La iniciativa total debe ser un entero no negativo.')
    }
    return { total }
  }

  if (draft.dice.every((value) => !value.trim())) return undefined
  const dice = draft.dice.map(Number)
  if (draft.dice.some((value) => !value.trim())
      || dice.some((value) => !Number.isInteger(value) || value < 0 || value > 10)) {
    throw new Error('Introduce los tres resultados de dados, cada uno entre 0 y 10.')
  }
  return { dice: dice.map((value) => value === 0 ? 10 : value) }
}

function getPointWarnings(character: Character) {
  const characterTotal = sumAttributeValues(character.characteristics)
  const skillTotal = sumAttributeValues(character.skills)
  const warnings: string[] = []
  if (characterTotal !== character.characterPoints) {
    warnings.push(`Características ${characterTotal}/${character.characterPoints}`)
  }
  if (skillTotal !== character.skillPoints) {
    warnings.push(`Habilidades ${skillTotal}/${character.skillPoints}`)
  }
  return warnings
}

function getMaximumWarning(character: Character, maximumValue: number) {
  const exceededAttributes = [
    ...Object.entries(character.characteristics),
    ...Object.entries(character.skills),
  ].filter(([, value]) => value > maximumValue)
  if (exceededAttributes.length === 0) return undefined
  const labels = exceededAttributes
    .map(([name, value]) => `${attributeLabels[name] ?? name} (${value})`)
    .join(', ')
  return `El máximo por atributo es ${maximumValue}. Valores excedidos: ${labels}.`
}

function getCharacterWarnings(character: Character, maximumValue: number) {
  const maximumWarning = getMaximumWarning(character, maximumValue)
  const pointWarnings = getPointWarnings(character)
  return maximumWarning ? [maximumWarning, ...pointWarnings] : pointWarnings
}

async function request<T>(url: string, options?: RequestInit): Promise<T> {
  const response = await fetch(url, {
    ...options,
    headers: { 'Content-Type': 'application/json', ...options?.headers },
  })
  if (!response.ok) {
    let message = `Error ${response.status}: ${response.statusText}`
    try {
      const body: unknown = await response.json()
      if (typeof body === 'object' && body !== null && 'message' in body) {
        const detail = body.message
        if (typeof detail === 'string') message = detail
      }
    } catch {
      // Some HTTP errors have no JSON body.
    }
    throw new Error(message)
  }
  const body = await response.text()
  return body ? JSON.parse(body) as T : undefined as T
}

function App() {
  const [campaigns, setCampaigns] = useState<Campaign[]>([])
  const [charactersData, setCharactersData] = useState<Character[]>([])
  const [selectedCharacterId, setSelectedCharacterId] = useState<string | null>(null)
  const [turns, setTurns] = useState<TurnState>({
    started: false,
    round: 0,
    currentTurn: 0,
    participants: [],
  })
  const [events, setEvents] = useState<GameEvent[]>([])
  const [dice, setDice] = useState<DiceResult | null>(null)
  const [rolls, setRolls] = useState<Record<string, RollResponse>>({})
  const [turnDialog, setTurnDialog] = useState<TurnDialog>(null)
  const [setupParticipantIds, setSetupParticipantIds] = useState<Set<string>>(new Set())
  const [setupInitiatives, setSetupInitiatives] =
    useState<Record<string, InitiativeDraft>>({})
  const [initiativeDraft, setInitiativeDraft] =
    useState<InitiativeDraft>(emptyInitiativeDraft)
  const [dirtyCharacters, setDirtyCharacters] = useState<Set<string>>(new Set())
  const [busyCharacter, setBusyCharacter] = useState<string | null>(null)
  const [error, setError] = useState('')
  const [createDialogOpen, setCreateDialogOpen] = useState(false)
  const [newCharacterName, setNewCharacterName] = useState('')
  const [characterToDelete, setCharacterToDelete] = useState<Character | null>(null)
  const createDialogRef = useRef<HTMLDialogElement>(null)
  const deleteDialogRef = useRef<HTMLDialogElement>(null)
  const turnDialogRef = useRef<HTMLDialogElement>(null)

  async function refreshEvents() {
    setEvents(await request<GameEvent[]>('/api/events'))
  }

  useEffect(() => {
    let active = true
    Promise.all([
      request<Campaign[]>('/api/campaigns'),
      request<Character[]>('/api/characters'),
      request<TurnState>('/api/turns'),
      request<GameEvent[]>('/api/events'),
    ])
      .then(([campaignData, characterData, turnData, eventData]) => {
        if (!active) return
        setCampaigns(campaignData)
        setCharactersData(characterData)
        setSelectedCharacterId(characterData[0]?.id ?? null)
        setTurns(turnData)
        setEvents(eventData)
      })
      .catch((reason: unknown) => {
        if (active) {
          setError(getErrorMessage(reason, 'No se pudo cargar la mesa.'))
        }
      })
    return () => {
      active = false
    }
  }, [])

  useEffect(() => {
    syncDialog(createDialogRef.current, createDialogOpen)
  }, [createDialogOpen])

  useEffect(() => {
    syncDialog(deleteDialogRef.current, characterToDelete !== null)
  }, [characterToDelete])

  useEffect(() => {
    syncDialog(turnDialogRef.current, turnDialog !== null)
  }, [turnDialog])

  const activeCampaign = campaigns.find((campaign) => campaign.selected)

  function updateCharacter(
    id: string,
    update: (character: Character) => Character,
  ) {
    setCharactersData((current) =>
      current.map((character) => (character.id === id ? update(character) : character)),
    )
    setDirtyCharacters((current) => new Set(current).add(id))
  }

  function updateAttribute(id: string, group: AttributeGroup, name: string, value: number) {
    updateCharacter(id, (character) => ({
      ...character,
      [group]: { ...character[group], [name]: value },
    }))
  }

  function updateAspect(id: string, group: AttributeGroup, name: string, value: string) {
    const aspectGroup = group === 'characteristics' ? 'characteristicAspects' : 'skillAspects'
    updateCharacter(id, (character) => ({
      ...character,
      [aspectGroup]: { ...character[aspectGroup], [name]: value },
    }))
  }

  async function saveCharacter(character: Character) {
    setError('')
    setBusyCharacter(character.id)
    try {
      const saved = await request<Character>(`/api/characters/${character.id}`, {
        method: 'PUT',
        body: JSON.stringify({
          name: character.name,
          characteristics: character.characteristics,
          skills: character.skills,
          characteristicAspects: character.characteristicAspects,
          skillAspects: character.skillAspects,
        }),
      })
      setCharactersData((current) =>
        current.map((item) => (item.id === saved.id ? saved : item)),
      )
      setDirtyCharacters((current) => {
        const next = new Set(current)
        next.delete(saved.id)
        return next
      })
      setTurns(await request<TurnState>('/api/turns'))
      await refreshEvents()
    } catch (reason) {
      setError(getErrorMessage(reason, 'No se pudo guardar la ficha.'))
    } finally {
      setBusyCharacter(null)
    }
  }

  function openCreateDialog() {
    setError('')
    setNewCharacterName('')
    setCreateDialogOpen(true)
  }

  async function createCharacter() {
    const name = newCharacterName.trim()
    if (!name) {
      setError('Escribe un nombre para la ficha.')
      return
    }
    setError('')
    setCreateDialogOpen(false)
    try {
      const character = await request<Character>('/api/characters', {
        method: 'POST',
        body: JSON.stringify({ name }),
      })
      setCharactersData((current) => [...current, character])
      setSelectedCharacterId(character.id)
      await refreshEvents()
    } catch (reason) {
      setError(getErrorMessage(reason, 'No se pudo crear la ficha.'))
    }
  }

  function openDeleteDialog(id: string) {
    const character = charactersData.find((item) => item.id === id)
    if (!character) return
    setError('')
    setCharacterToDelete(character)
  }

  async function deleteCharacter(id: string) {
    setError('')
    setCharacterToDelete(null)
    try {
      await request<void>(`/api/characters/${id}`, { method: 'DELETE' })
      const remaining = charactersData.filter((item) => item.id !== id)
      setCharactersData(remaining)
      setSelectedCharacterId((current) => current === id ? remaining[0]?.id ?? null : current)
      setDirtyCharacters((current) => {
        const next = new Set(current)
        next.delete(id)
        return next
      })
      setRolls((current) => {
        const next = { ...current }
        delete next[id]
        return next
      })
      setTurns(await request<TurnState>('/api/turns'))
      await refreshEvents()
    } catch (reason) {
      setError(getErrorMessage(reason, 'No se pudo eliminar la ficha.'))
    }
  }

  async function rollForCharacter(id: string, payload: RollRequest) {
    setError('')
    try {
      const result = await request<RollResponse>(`/api/characters/${id}/rolls`, {
        method: 'POST',
        body: JSON.stringify(payload),
      })
      setRolls((current) => ({ ...current, [id]: result }))
      await refreshEvents()
    } catch (reason) {
      setError(getErrorMessage(reason, 'No se pudo realizar la tirada.'))
    }
  }

  async function rollDice() {
    setError('')
    try {
      setDice(await request<DiceResult>('/api/dice/roll'))
      await refreshEvents()
    } catch (reason) {
      setError(getErrorMessage(reason, 'No se pudieron lanzar los dados.'))
    }
  }

  async function changeCampaign(level: string) {
    setError('')
    try {
      const campaignData = await request<Campaign[]>('/api/campaign', {
        method: 'PUT',
        body: JSON.stringify({ level }),
      })
      const characterData = await request<Character[]>('/api/characters')
      setCampaigns(campaignData)
      setCharactersData(characterData)
      await refreshEvents()
    } catch (reason) {
      setError(getErrorMessage(reason, 'No se pudo cambiar el nivel de campaña.'))
    }
  }

  function openCombatDialog() {
    setError('')
    setSetupParticipantIds(new Set(charactersData.map((character) => character.id)))
    setSetupInitiatives({})
    setTurnDialog({ kind: 'setup' })
  }

  function toggleSetupParticipant(id: string, selected: boolean) {
    setSetupParticipantIds((current) => {
      const next = new Set(current)
      if (selected) next.add(id)
      else next.delete(id)
      return next
    })
  }

  function toggleSetupManualInitiative(id: string, enabled: boolean) {
    setSetupInitiatives((current) => {
      const next = { ...current }
      if (enabled) next[id] = emptyInitiativeDraft()
      else delete next[id]
      return next
    })
  }

  function updateSetupInitiative(id: string, draft: InitiativeDraft) {
    setSetupInitiatives((current) => ({ ...current, [id]: draft }))
  }

  async function startCombat(form: HTMLFormElement) {
    setError('')
    try {
      const selectedParticipantIds = new FormData(form)
        .getAll('participantIds')
        .filter((id): id is string => typeof id === 'string')
      if (selectedParticipantIds.length === 0) {
        throw new Error('Selecciona al menos un personaje para el combate.')
      }

      const initiatives: Record<string, ManualInitiativeRequest> = {}
      for (const id of selectedParticipantIds) {
        const draft = setupInitiatives[id]
        if (!draft) continue
        const initiative = parseInitiativeDraft(draft)
        if (!initiative) throw new Error('Completa la iniciativa manual o desactívala.')
        initiatives[id] = initiative
      }
      const updatedTurns = await request<TurnState>('/api/turns/start', {
        method: 'POST',
        body: JSON.stringify({
          participantIds: selectedParticipantIds,
          initiatives,
        }),
      })
      setTurns(updatedTurns)
      setTurnDialog(null)
      await refreshEvents()
    } catch (reason) {
      setError(getErrorMessage(reason, 'No se pudo iniciar el combate.'))
    }
  }

  async function repeatInitiative(id: string) {
    setError('')
    try {
      setTurns(await request<TurnState>(`/api/turns/participants/${id}/initiative/roll`, {
        method: 'POST',
      }))
      await refreshEvents()
    } catch (reason) {
      setError(getErrorMessage(reason, 'No se pudo repetir la iniciativa.'))
    }
  }

  async function removeTurnParticipant(id: string) {
    setError('')
    try {
      setTurns(await request<TurnState>(`/api/turns/participants/${id}`, {
        method: 'DELETE',
      }))
      await refreshEvents()
    } catch (reason) {
      setError(getErrorMessage(reason, 'No se pudo retirar el personaje del turn tracker.'))
    }
  }

  function openManualInitiativeDialog(participant: TurnParticipant) {
    setError('')
    setInitiativeDraft(emptyInitiativeDraft())
    setTurnDialog({ kind: 'manual', participant })
  }

  async function saveManualInitiative() {
    if (turnDialog?.kind !== 'manual') return
    setError('')
    try {
      const initiative = parseInitiativeDraft(initiativeDraft)
      if (!initiative) throw new Error('Introduce los resultados de la iniciativa.')
      setTurns(await request<TurnState>(
        `/api/turns/participants/${turnDialog.participant.id}/initiative`,
        { method: 'PUT', body: JSON.stringify(initiative) },
      ))
      setTurnDialog(null)
      await refreshEvents()
    } catch (reason) {
      setError(getErrorMessage(reason, 'No se pudo guardar la iniciativa.'))
    }
  }

  function openRoundEndDialog() {
    if (turns.participants.length === 0) return
    setError('')
    setSetupParticipantIds(new Set(turns.participants.map((participant) => participant.id)))
    setSetupInitiatives({})
    setTurnDialog({ kind: 'round-end' })
  }

  async function submitTurnAdvance(payload: {
    participantIds?: string[]
    initiatives?: Record<string, ManualInitiativeRequest>
    participantId?: string
    initiative?: ManualInitiativeRequest
    addParticipantIds: string[]
    removeParticipantIds?: string[]
    roundComplete?: boolean
  }) {
    setError('')
    try {
      setTurns(await request<TurnState>('/api/turns/next', {
        method: 'POST',
        body: JSON.stringify(payload),
      }))
      setTurnDialog(null)
      await refreshEvents()
    } catch (reason) {
      setError(getErrorMessage(reason, 'No se pudo avanzar el turno.'))
    }
  }

  function advanceTurn() {
    if (turns.currentTurn === turns.participants.length - 1) {
      openRoundEndDialog()
      return
    }
    void submitTurnAdvance({ addParticipantIds: [] })
  }

  async function finishRound(form: HTMLFormElement) {
    try {
      const participantIds = new FormData(form)
        .getAll('participantIds')
        .filter((id): id is string => typeof id === 'string')
      if (participantIds.length === 0) {
        throw new Error('Selecciona al menos un personaje para la siguiente ronda.')
      }
      const initiatives: Record<string, ManualInitiativeRequest> = {}
      for (const id of participantIds) {
        const draft = setupInitiatives[id]
        if (!draft) continue
        const initiative = parseInitiativeDraft(draft)
        if (!initiative) throw new Error('Completa la iniciativa manual o desactívala.')
        initiatives[id] = initiative
      }
      const payload: {
        participantIds: string[]
        initiatives: Record<string, ManualInitiativeRequest>
        addParticipantIds: string[]
        roundComplete: boolean
      } = {
        participantIds,
        initiatives,
        addParticipantIds: [],
        roundComplete: true,
      }
      await submitTurnAdvance(payload)
    } catch (reason) {
      setError(getErrorMessage(reason, 'No se pudo cerrar la ronda.'))
    }
  }

  async function resetTurns() {
    setError('')
    try {
      setTurns(await request<TurnState>('/api/turns', { method: 'DELETE' }))
      await refreshEvents()
    } catch (reason) {
      setError(getErrorMessage(reason, 'No se pudo reiniciar el turno.'))
    }
  }

  async function clearEvents() {
    setError('')
    try {
      setEvents(await request<GameEvent[]>('/api/events', { method: 'DELETE' }))
    } catch (reason) {
      setError(getErrorMessage(reason, 'No se pudo limpiar la consola.'))
    }
  }

  const activeParticipant = turns.started ? turns.participants[turns.currentTurn] : undefined
  const selectedCharacter = charactersData.find((character) => character.id === selectedCharacterId)
  const selectedMaximumWarning = selectedCharacter && activeCampaign
    ? getMaximumWarning(selectedCharacter, activeCampaign.maximumValue)
    : undefined
  const selectedCharacterWarnings = selectedCharacter ? getPointWarnings(selectedCharacter) : []

  return (
    <main className="app">
      <dialog
        aria-labelledby="turn-dialog-title"
        className="character-dialog turn-dialog"
        onCancel={(event) => {
          event.preventDefault()
          setTurnDialog(null)
        }}
        ref={turnDialogRef}
      >
        {turnDialog?.kind === 'setup' && (
          <form
            onSubmit={(event) => {
              event.preventDefault()
              void startCombat(event.currentTarget)
            }}
          >
            <h2 id="turn-dialog-title">Empezar combate</h2>
            <p>Selecciona los participantes. Si no introduces una iniciativa, se tirará automáticamente.</p>
            <ul className="setup-participant-list">
              {charactersData.map((character) => {
                const selected = setupParticipantIds.has(character.id)
                const manualDraft = setupInitiatives[character.id]
                return (
                  <li key={character.id}>
                    <label className="participant-choice">
                      <input
                        checked={selected}
                        onChange={(event) =>
                          toggleSetupParticipant(character.id, event.target.checked)
                        }
                        name="participantIds"
                        type="checkbox"
                        value={character.id}
                      />
                      <strong>{character.name}</strong>
                    </label>
                    {selected && (
                      <div className="setup-initiative">
                        <label className="manual-initiative-toggle">
                          <input
                            checked={Boolean(manualDraft)}
                            onChange={(event) =>
                              toggleSetupManualInitiative(character.id, event.target.checked)
                            }
                            type="checkbox"
                          />
                          Introducir iniciativa manual
                        </label>
                        {manualDraft && (
                          <InitiativeFields draft={manualDraft} onChange={(draft) =>
                            updateSetupInitiative(character.id, draft)
                          } />
                        )}
                      </div>
                    )}
                  </li>
                )
              })}
            </ul>
            {error && <p className="dialog-error" role="alert">{error}</p>}
            <div className="dialog-actions">
              <button
                className="button-secondary"
                onClick={() => setTurnDialog(null)}
                type="button"
              >
                Cancelar
              </button>
              <button type="submit">Iniciar</button>
            </div>
          </form>
        )}
        {turnDialog?.kind === 'manual' && (
          <form
            onSubmit={(event) => {
              event.preventDefault()
              void saveManualInitiative()
            }}
          >
            <h2 id="turn-dialog-title">Introducir iniciativa</h2>
            <p>Iniciativa de <strong>{turnDialog.participant.name}</strong>.</p>
            <InitiativeFields draft={initiativeDraft} onChange={setInitiativeDraft} />
            {error && <p className="dialog-error" role="alert">{error}</p>}
            <div className="dialog-actions">
              <button
                className="button-secondary"
                onClick={() => setTurnDialog(null)}
                type="button"
              >
                Cancelar
              </button>
              <button type="submit">Guardar iniciativa</button>
            </div>
          </form>
        )}
        {turnDialog?.kind === 'round-end' && (
          <form
            onSubmit={(event) => {
              event.preventDefault()
              void finishRound(event.currentTarget)
            }}
          >
            <h2 id="turn-dialog-title">Siguiente ronda</h2>
            <p>Selecciona los participantes. Si no introduces una iniciativa, se tirará automáticamente.</p>
            <ul className="setup-participant-list">
              {charactersData.map((character) => {
                const selected = setupParticipantIds.has(character.id)
                const manualDraft = setupInitiatives[character.id]
                return (
                  <li key={character.id}>
                    <label className="participant-choice">
                      <input
                        checked={selected}
                        onChange={(event) =>
                          toggleSetupParticipant(character.id, event.target.checked)
                        }
                        name="participantIds"
                        type="checkbox"
                        value={character.id}
                      />
                      <strong>{character.name}</strong>
                    </label>
                    {selected && (
                      <div className="setup-initiative">
                        <label className="manual-initiative-toggle">
                          <input
                            checked={Boolean(manualDraft)}
                            onChange={(event) =>
                              toggleSetupManualInitiative(character.id, event.target.checked)
                            }
                            type="checkbox"
                          />
                          Introducir iniciativa manual
                        </label>
                        {manualDraft && (
                          <InitiativeFields draft={manualDraft} onChange={(draft) =>
                            updateSetupInitiative(character.id, draft)
                          } />
                        )}
                      </div>
                    )}
                  </li>
                )
              })}
            </ul>
            {error && <p className="dialog-error" role="alert">{error}</p>}
            <div className="dialog-actions">
              <button
                className="button-secondary"
                onClick={() => setTurnDialog(null)}
                type="button"
              >
                Cancelar
              </button>
              <button type="submit">Iniciar siguiente ronda</button>
            </div>
          </form>
        )}
      </dialog>

      <dialog
        aria-labelledby="create-character-title"
        className="character-dialog"
        onCancel={(event) => {
          event.preventDefault()
          setCreateDialogOpen(false)
        }}
        ref={createDialogRef}
      >
        <form
          onSubmit={(event) => {
            event.preventDefault()
            void createCharacter()
          }}
        >
          <h2 id="create-character-title">Nueva ficha</h2>
          <p>Escribe el nombre del personaje.</p>
          <label className="dialog-field" htmlFor="new-character-name">
            Nombre del personaje
            <input
              autoFocus
              id="new-character-name"
              onChange={(event) => {
                setNewCharacterName(event.target.value)
                setError('')
              }}
              required
              value={newCharacterName}
            />
          </label>
          {error && <p className="dialog-error" role="alert">{error}</p>}
          <div className="dialog-actions">
            <button
              className="button-secondary"
              onClick={() => setCreateDialogOpen(false)}
              type="button"
            >
              Cancelar
            </button>
            <button type="submit">Crear ficha</button>
          </div>
        </form>
      </dialog>

      <dialog
        aria-describedby="delete-character-description"
        aria-labelledby="delete-character-title"
        className="character-dialog"
        onCancel={(event) => {
          event.preventDefault()
          setCharacterToDelete(null)
        }}
        ref={deleteDialogRef}
      >
        {characterToDelete && (
          <div>
            <h2 id="delete-character-title">Eliminar ficha</h2>
            <p id="delete-character-description">
              ¿Seguro que quieres eliminar la ficha de <strong>{characterToDelete.name}</strong>?
              Esta acción no se puede deshacer.
            </p>
            <div className="dialog-actions">
              <button
                className="button-secondary"
                onClick={() => setCharacterToDelete(null)}
                type="button"
              >
                Cancelar
              </button>
              <button
                className="button-danger"
                onClick={() => void deleteCharacter(characterToDelete.id)}
                type="button"
              >
                Eliminar ficha
              </button>
            </div>
          </div>
        )}
      </dialog>

      <header className="page-header">
        <div>
          <p className="eyebrow">Roleplay Hitos</p>
          <h1>Tabla de campaña</h1>
          <p className="subtitle">Fichas, tiradas y turnos de la mesa</p>
        </div>
        <span className="connection-status"><span /> API conectada</span>
      </header>

      {error && <div className="alert" role="alert">{error}</div>}

      <div className="dashboard-grid">
        <section className="characters-section">
          <div className="section-heading">
            <div>
              <p className="section-kicker">Personajes</p>
              <h2>Fichas de la mesa</h2>
            </div>
            <div className="character-toolbar">
              <span className="muted">{charactersData.length} fichas</span>
              {selectedCharacter && (
                <button
                  className="button-danger"
                  type="button"
                  onClick={() => openDeleteDialog(selectedCharacter.id)}
                >
                  Eliminar ficha
                </button>
              )}
              <button type="button" onClick={openCreateDialog}>
                + Añadir ficha
              </button>
            </div>
          </div>
          {charactersData.length > 0 && (
            <div className="character-tabs" role="tablist" aria-label="Fichas de personajes">
              {charactersData.map((character) => {
                const warnings = getCharacterWarnings(character, activeCampaign?.maximumValue ?? 7)
                return (
                  <button
                    aria-controls={`panel-${character.id}`}
                    aria-selected={character.id === selectedCharacterId}
                    className={`character-tab ${character.id === selectedCharacterId ? 'active' : ''}`}
                    id={`tab-${character.id}`}
                    key={character.id}
                    onClick={() => setSelectedCharacterId(character.id)}
                    role="tab"
                    type="button"
                  >
                    {character.name}
                    {warnings.length > 0 && (
                      <span
                        aria-label={`Aviso: ${warnings.join(', ')}`}
                        className="warning-indicator"
                        title={warnings.join(' · ')}
                      >
                        !
                      </span>
                    )}
                  </button>
                )
              })}
            </div>
          )}
          {selectedCharacter ? (
            <div
              aria-labelledby={`tab-${selectedCharacter.id}`}
              className="character-tab-panel"
              id={`panel-${selectedCharacter.id}`}
              role="tabpanel"
            >
              {selectedMaximumWarning && (
                <div className="sheet-warning" role="status">
                  Aviso: {selectedMaximumWarning}
                </div>
              )}
              {selectedCharacterWarnings.length > 0 && (
                <div className="sheet-warning" role="status">
                  Aviso: la suma de puntos no coincide con el presupuesto de la campaña. {selectedCharacterWarnings.join(' · ')}.
                </div>
              )}
              <CharacterCard
                key={selectedCharacter.id}
                character={selectedCharacter}
                isDirty={dirtyCharacters.has(selectedCharacter.id)}
                isSaving={busyCharacter === selectedCharacter.id}
                roll={rolls[selectedCharacter.id]}
                onNameChange={(name) =>
                  updateCharacter(selectedCharacter.id, (item) => ({ ...item, name }))
                }
                onAttributeChange={(group, name, value) =>
                  updateAttribute(selectedCharacter.id, group, name, value)
                }
                onAspectChange={(group, name, value) =>
                  updateAspect(selectedCharacter.id, group, name, value)
                }
                onSave={() => void saveCharacter(selectedCharacter)}
                onRoll={(payload) => void rollForCharacter(selectedCharacter.id, payload)}
              />
            </div>
          ) : (
            <div className="empty-state">No hay fichas todavía. Añade una para comenzar.</div>
          )}
        </section>

        <aside className="side-column">
          <section className="dice-panel" aria-label="Lanzador de dados">
            <div>
              <p className="section-kicker">Tirada general · 3d10</p>
              <div className="dice">
                {[dice?.minimum, dice?.center, dice?.maximum].map((value, index) => (
                  <div className="die" key={index}>{value ?? '?'}</div>
                ))}
              </div>
              {dice?.special && <p className="special-roll">{dice.special}</p>}
            </div>
            <button type="button" onClick={rollDice}>Lanzar dados</button>
          </section>

          <details className="campaign-section" open>
            <summary className="section-heading campaign-summary">
              <div>
                <p className="section-kicker">Reglas</p>
                <h2>Niveles de campaña</h2>
              </div>
            </summary>
            {activeCampaign && (
              <div className="campaign-details">
                <label className="campaign-select">
                  Campaña activa
                  <select
                    value={activeCampaign.name}
                    onChange={(event) => void changeCampaign(event.target.value)}
                  >
                    {campaigns.map((campaign) => (
                      <option key={campaign.name} value={campaign.name}>
                        {campaignLabels[campaign.name] ?? campaign.name}
                      </option>
                    ))}
                  </select>
                </label>
                <div className="campaign-grid selected-campaign">
                  <article className="campaign-card selected">
                    <h3>{campaignLabels[activeCampaign.name] ?? activeCampaign.name}</h3>
                    <dl>
                      <div><dt>Características</dt><dd>{activeCampaign.characterPoints}</dd></div>
                      <div><dt>Máximo por atributo</dt><dd>{activeCampaign.maximumValue}</dd></div>
                      <div><dt>Habilidades</dt><dd>{activeCampaign.skillPoints}</dd></div>
                      <div><dt>Drama</dt><dd>{activeCampaign.drama}</dd></div>
                    </dl>
                  </article>
                </div>
              </div>
            )}
          </details>

          <section className="panel turn-panel">
            <div className="section-heading">
              <div>
                <p className="section-kicker">Iniciativa</p>
                <h2>Orden de turnos</h2>
              </div>
              {turns.started && <span className="round-badge">Ronda {turns.round}</span>}
            </div>
            {turns.started ? (
              <ol className="turn-list">
                {turns.participants.map((participant, index) => (
                  <li
                    className={index === turns.currentTurn ? 'current-turn' : ''}
                    key={participant.id}
                  >
                    <span className="turn-number">{index + 1}</span>
                    <span className="turn-name">
                      <span className="turn-character-name">{participant.name}</span>
                      {index === turns.currentTurn && <span className="turn-now">Ahora</span>}
                    </span>
                    <div className="turn-participant-actions">
                      <button
                        aria-label={`Retirar a ${participant.name} del turn tracker`}
                        className="text-button turn-action-button"
                        onClick={() => void removeTurnParticipant(participant.id)}
                        title="Retirar del turn tracker"
                        type="button"
                      >
                        <svg aria-hidden="true" viewBox="0 0 24 24">
                          <path d="M4 7h16M10 11v6m4-6v6M6 7l1 14h10l1-14M9 7V4h6v3" />
                        </svg>
                      </button>
                      <button
                        aria-label={`Repetir tirada de iniciativa de ${participant.name}`}
                        className="text-button turn-action-button"
                        onClick={() => void repeatInitiative(participant.id)}
                        title="Repetir tirada"
                        type="button"
                      >
                        <svg aria-hidden="true" viewBox="0 0 24 24">
                          <path d="M20 7v5h-5M4.8 9A7 7 0 0 1 17 6l3 6M4 17v-5h5m10.2 3A7 7 0 0 1 7 18l-3-6" />
                        </svg>
                      </button>
                      <button
                        aria-label={`Introducir iniciativa de ${participant.name}`}
                        className="text-button turn-action-button"
                        onClick={() => openManualInitiativeDialog(participant)}
                        title="Introducir iniciativa"
                        type="button"
                      >
                        <svg aria-hidden="true" viewBox="0 0 24 24">
                          <path d="m15 5 4 4M4 20l4.5-1 10-10a2.1 2.1 0 0 0-3-3l-10 10L4 20Z" />
                        </svg>
                      </button>
                    </div>
                    <span className="turn-initiative">
                      {participant.initiative}
                      {participant.dice && (
                        <small>
                          ({participant.dice.minimum}, {participant.dice.center}, {participant.dice.maximum})
                        </small>
                      )}
                      {!participant.dice && <small>Manual</small>}
                    </span>
                  </li>
                ))}
              </ol>
            ) : (
              <p className="muted">Inicia el orden con los personajes de la mesa.</p>
            )}
            {activeParticipant && (
              <p className="active-turn">Turno actual: <strong>{activeParticipant.name}</strong></p>
            )}
            <div className="button-row">
              {!turns.started ? (
                <button type="button" onClick={openCombatDialog}>Empezar combate</button>
              ) : (
                <button type="button" onClick={advanceTurn}>Siguiente turno</button>
              )}
              <button
                className="button-secondary"
                type="button"
                onClick={() => void resetTurns()}
              >
                Reiniciar
              </button>
            </div>
          </section>

          <section className="panel console-panel">
            <div className="section-heading">
              <div>
                <p className="section-kicker">Actividad de la mesa</p>
                <h2>Consola</h2>
              </div>
              <button className="text-button" type="button" onClick={clearEvents}>Limpiar</button>
            </div>
            <ol className="event-list">
              {events.length === 0 ? (
                <li className="muted">Las tiradas y acciones aparecerán aquí.</li>
              ) : events.map((event, index) => (
                <li key={`${event.createdAt}-${index}`}>
                  <time>{new Date(event.createdAt).toLocaleTimeString()}</time>
                  <span>{event.message}</span>
                </li>
              ))}
            </ol>
          </section>
        </aside>
      </div>
    </main>
  )
}

function InitiativeFields({
  draft,
  onChange,
}: {
  draft: InitiativeDraft
  onChange: (draft: InitiativeDraft) => void
}) {
  function updateDie(index: number, value: string) {
    const dice: InitiativeDraft['dice'] = [
      draft.dice[0],
      draft.dice[1],
      draft.dice[2],
    ]
    dice[index] = value
    onChange({ ...draft, dice })
  }

  return (
    <div className="initiative-fields">
      <label className="dialog-field">
        Tipo de entrada
        <select
          onChange={(event) =>
            onChange({ ...draft, mode: event.target.value as InitiativeDraft['mode'] })
          }
          value={draft.mode}
        >
          <option value="dice">Tirada de tres dados (d10)</option>
          <option value="total">Iniciativa total</option>
        </select>
      </label>
      {draft.mode === 'dice' ? (
        <>
          <div className="initiative-dice-inputs">
            {draft.dice.map((value, index) => (
              <label className="dialog-field" key={index}>
                Dado {index + 1}
                <input
                  max="10"
                  min="0"
                  onChange={(event) => updateDie(index, event.target.value)}
                  step="1"
                  type="number"
                  value={value}
                />
              </label>
            ))}
          </div>
          <small className="muted">El valor 0 cuenta como 10.</small>
        </>
      ) : (
        <label className="dialog-field">
          Iniciativa total
          <input
            min="0"
            onChange={(event) => onChange({ ...draft, total: event.target.value })}
            step="1"
            type="number"
            value={draft.total}
          />
        </label>
      )}
    </div>
  )
}

type CharacterCardProps = {
  character: Character
  isDirty: boolean
  isSaving: boolean
  roll?: RollResponse
  onNameChange: (name: string) => void
  onAttributeChange: (group: AttributeGroup, name: string, value: number) => void
  onAspectChange: (group: AttributeGroup, name: string, value: string) => void
  onSave: () => void
  onRoll: (payload: RollRequest) => void
}

function CharacterCard({
  character,
  isDirty,
  isSaving,
  roll,
  onNameChange,
  onAttributeChange,
  onAspectChange,
  onSave,
  onRoll,
}: CharacterCardProps) {
  const [rollType, setRollType] = useState<RollType>('STAMINA')
  const [characteristic, setCharacteristic] = useState(characteristics[0])
  const [skill, setSkill] = useState(skills[0])
  const characterPointTotal = sumAttributeValues(character.characteristics)
  const skillPointTotal = sumAttributeValues(character.skills)

  function submitRoll() {
    onRoll({
      type: rollType,
      characteristic: rollType === 'CHARACTERISTIC' || rollType === 'CHARACTERISTIC_AND_SKILL'
        ? characteristic
        : undefined,
      skill: rollType === 'CHARACTERISTIC_AND_SKILL' ? skill : undefined,
    })
  }

  return (
    <article className="character-card">
      <div className="character-heading">
        <input
          aria-label="Nombre del personaje"
          className="character-name"
          value={character.name}
          onChange={(event) => onNameChange(event.target.value)}
        />
        <span className="drama-badge">Drama {character.drama}</span>
      </div>

      <div className="attribute-columns">
        <AttributeEditor
          title="Características"
          names={characteristics}
          values={character.characteristics}
          aspects={character.characteristicAspects}
          total={characterPointTotal}
          expected={character.characterPoints}
          onChange={(name, value) => onAttributeChange('characteristics', name, value)}
          onAspectChange={(name, value) => onAspectChange('characteristics', name, value)}
        />
        <AttributeEditor
          title="Habilidades"
          names={skills}
          values={character.skills}
          aspects={character.skillAspects}
          total={skillPointTotal}
          expected={character.skillPoints}
          onChange={(name, value) => onAttributeChange('skills', name, value)}
          onAspectChange={(name, value) => onAspectChange('skills', name, value)}
        />
      </div>

      <div className="derived-stats">
        <Stat label="Iniciativa" value={character.initiative} />
        <Stat label="Aguante" value={character.stamina} />
        <Stat label="Resistencia" value={character.resistanceTotal} />
        <Stat label="Defensa" value={character.defense} />
        <Stat label="Desprevenido" value={character.unawareDefense} />
        <Stat label="CAC" value={character.cac} />
        <Stat label="DIS" value={character.dis} />
      </div>

      <div className="character-actions">
        <label>
          Acción
          <select value={rollType} onChange={(event) => setRollType(event.target.value as RollType)}>
            <option value="STAMINA">Aguante</option>
            <option value="CHARACTERISTIC">Característica</option>
            <option value="CHARACTERISTIC_AND_SKILL">Característica + habilidad</option>
          </select>
        </label>
        {(rollType === 'CHARACTERISTIC' || rollType === 'CHARACTERISTIC_AND_SKILL') && (
          <label>
            Característica
            <select value={characteristic} onChange={(event) => setCharacteristic(event.target.value)}>
              {characteristics.map((name) => (
                <option key={name} value={name}>
                  {name}{character.characteristicAspects[name] ? `: "${character.characteristicAspects[name]}"` : ''}
                </option>
              ))}
            </select>
          </label>
        )}
        {rollType === 'CHARACTERISTIC_AND_SKILL' && (
          <label>
            Habilidad
            <select value={skill} onChange={(event) => setSkill(event.target.value)}>
              {skills.map((name) => (
                <option key={name} value={name}>
                  {attributeLabels[name] ?? name}{character.skillAspects[name] ? `: "${character.skillAspects[name]}"` : ''}
                </option>
              ))}
            </select>
          </label>
        )}
        <button className="button-secondary" type="button" onClick={submitRoll}>Tirar</button>
      </div>

      {roll && (
        <div className="roll-result" aria-live="polite">
          <strong>{roll.total}</strong>
          <span>{roll.message}</span>
          <small>Dados: {roll.dice.minimum}, {roll.dice.center}, {roll.dice.maximum}</small>
        </div>
      )}

      <div className="save-row">
        <span className={isDirty ? 'unsaved' : 'saved'}>
          {isDirty ? 'Cambios sin guardar' : 'Ficha guardada'}
        </span>
        <button type="button" onClick={onSave} disabled={!isDirty || isSaving}>
          {isSaving ? 'Guardando…' : 'Guardar ficha'}
        </button>
      </div>
    </article>
  )
}

type AttributeEditorProps = {
  title: string
  names: string[]
  values: Record<string, number>
  aspects: Record<string, string>
  total: number
  expected: number
  onChange: (name: string, value: number) => void
  onAspectChange: (name: string, value: string) => void
}

function AttributeEditor({
  title,
  names,
  values,
  aspects,
  total,
  expected,
  onChange,
  onAspectChange,
}: AttributeEditorProps) {
  return (
    <fieldset className="attribute-editor">
      <legend>{title} <span className={total === expected ? 'points-valid' : 'points-invalid'}>
        {total}/{expected} pts
      </span></legend>
      {names.map((name) => (
        <label className="attribute-row" key={name}>
          <span>{attributeLabels[name] ?? name}</span>
          <input
            aria-label={`${attributeLabels[name] ?? name} (${title})`}
            type="number"
            min="0"
            max="12"
            value={values[name] ?? 0}
            onChange={(event) => onChange(name, Number(event.target.value))}
          />
          <input
            aria-label={`Aspecto de ${attributeLabels[name] ?? name} (${title})`}
            type="text"
            placeholder="Aspecto"
            value={aspects[name] ?? ''}
            onChange={(event) => onAspectChange(name, event.target.value)}
          />
        </label>
      ))}
    </fieldset>
  )
}

function Stat({ label, value }: { label: string; value: number }) {
  return (
    <div className="stat">
      <span>{label}</span>
      <strong>{value}</strong>
    </div>
  )
}

export default App

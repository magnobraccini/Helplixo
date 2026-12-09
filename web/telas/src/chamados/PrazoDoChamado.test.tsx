import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, it, vi } from 'vitest'
import type { Chamado, Prazo } from '../api/chamados'
import { servidorFalso } from '../teste/servidorFalso'
import { PrazoDoChamado } from './PrazoDoChamado'

const PRAZO: Prazo = { minutos: 240, restante: 90, venceEm: '2026-11-26T11:30:00', situacao: 'no prazo', pausa: null }
const chamado = (p: Partial<Chamado> = {}): Chamado => ({
  numero: '177450',
  nSemin: null,
  setor: 'Protocolo - SEAD',
  contato: 'Ana',
  email: null,
  problema: 'Impressora',
  descricao: 'x',
  observacao: null,
  tecnico: 'Diego',
  area: 'Sup. Técnico',
  status: 'Em andamento',
  urgencia: 'Alta',
  ocorrencia: 'Defeito',
  naoComputavel: false,
  abertoEm: '2026-11-26T08:00:00',
  andamento: [],
  fechamento: null,
  prazo: PRAZO,
  ...p,
})

afterEach(() => vi.unstubAllGlobals())

it('o técnico do chamado pausa o prazo com motivo e depois retoma', async () => {
  const pausado = chamado({
    prazo: { ...PRAZO, venceEm: null, situacao: 'pausado', pausa: { desde: '2026-11-26T10:00:00', motivo: 'Vai trazer o aparelho.', quem: 'Diego' } },
  })
  const { pedidos } = servidorFalso({
    'POST /api/chamados/177450/pausa': () => ({ corpo: pausado }),
    'POST /api/chamados/177450/retomar': () => ({ corpo: chamado() }),
  })
  const aoMudar = vi.fn()
  const quem = { usuario: 'Diego', cargo: 'Técnico' }
  const { rerender } = render(<PrazoDoChamado chamado={chamado()} quem={quem} aoMudar={aoMudar} />)
  expect(screen.getByText('Prazo: vence em 1h30')).toBeInTheDocument()

  await userEvent.click(screen.getByRole('button', { name: 'Aguardando solicitante' }))
  await userEvent.type(screen.getByRole('textbox', { name: 'Motivo da pausa' }), 'Vai trazer o aparelho.')
  await userEvent.click(screen.getByRole('button', { name: 'Pausar prazo' }))
  expect(pedidos.at(-1)).toMatchObject({ metodo: 'POST', corpo: { motivo: 'Vai trazer o aparelho.' }, cabecalhos: { 'x-usuario': 'Diego' } })
  expect(aoMudar).toHaveBeenCalledWith(pausado, 'Prazo do chamado 177450 pausado: aguardando solicitante.')

  rerender(<PrazoDoChamado chamado={pausado} quem={quem} aoMudar={aoMudar} />)
  expect(screen.getByText('Prazo: pausado')).toBeInTheDocument()
  expect(screen.getByText(/Aguardando solicitante desde 26\/11 às 10:00 \(Diego\): Vai trazer o aparelho\./)).toBeInTheDocument()
  await userEvent.click(screen.getByRole('button', { name: 'Retomar prazo' }))
  expect(pedidos.at(-1)?.url).toBe('/api/chamados/177450/retomar')
})

it('mostra o erro do servidor', async () => {
  servidorFalso({
    'POST /api/chamados/177450/pausa': () => ({ status: 422, corpo: { erros: ['Escreva o motivo da pausa (pelo menos 5 letras).'] } }),
  })
  render(<PrazoDoChamado chamado={chamado()} quem={{ usuario: 'Rafael', cargo: 'Chefe de TI' }} aoMudar={vi.fn()} />)
  await userEvent.click(screen.getByRole('button', { name: 'Aguardando solicitante' }))
  await userEvent.click(screen.getByRole('button', { name: 'Pausar prazo' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('Escreva o motivo da pausa')
})

it('quem não é o técnico do chamado nem o Chefe de TI só vê o prazo', () => {
  render(<PrazoDoChamado chamado={chamado()} quem={{ usuario: 'Magno', cargo: 'Técnico' }} aoMudar={vi.fn()} />)
  expect(screen.getByText('Prazo: vence em 1h30')).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: 'Aguardando solicitante' })).not.toBeInTheDocument()
})

it('chamado fechado mostra se cumpriu o prazo, sem botões', () => {
  render(
    <PrazoDoChamado
      chamado={chamado({ status: 'Fechado', prazo: { ...PRAZO, venceEm: null, situacao: 'cumprido' } })}
      quem={{ usuario: 'Rafael', cargo: 'Chefe de TI' }}
      aoMudar={vi.fn()}
    />,
  )
  expect(screen.getByText('Prazo: cumprido')).toBeInTheDocument()
  expect(screen.queryByRole('button')).not.toBeInTheDocument()
})

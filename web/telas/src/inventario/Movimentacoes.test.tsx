import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Chamado } from '../api/chamados'
import { FormResultado } from '../chamados/FormResultado'
import { formularioNovo, type DadosFormulario } from '../chamados/estado'
import { LISTAS_OK, SAUDE_OK, servidorFalso } from '../teste/servidorFalso'
import { ListaMovimentacoes } from './ListaMovimentacoes'

afterEach(() => vi.unstubAllGlobals())

const LINHAS = [
  { movimentacao: { nSemin: 'IM04', de: 'Tributação - SEFAZ', para: 'Assistência técnica', motivo: 'Erro no fusor', quando: '2026-11-25T09:30:00', tecnico: 'Diego', chamado: '177456' }, item: 'Impressora HP M428' },
  { movimentacao: { nSemin: 'EC775', de: 'Assistência técnica', para: 'Depósito da TI', motivo: 'Voltou do conserto', quando: '2026-11-23T10:40:00', tecnico: 'Magno', chamado: '' }, item: '' },
]

describe('aba Movimentações', () => {
  it('lista do período, abre a máquina e o chamado, e manda a busca ao servidor', async () => {
    const { pedidos } = servidorFalso({ ...SAUDE_OK, ...LISTAS_OK, 'GET /api/inventario/movimentacoes': () => ({ corpo: LINHAS }) })
    const aoAbrirMaquina = vi.fn()
    const aoAbrirChamado = vi.fn()
    render(<ListaMovimentacoes agora={Date.now()} aoAbrirMaquina={aoAbrirMaquina} aoAbrirChamado={aoAbrirChamado} />)

    expect(await screen.findByText('2 movimentação(ões) nos últimos 30 dias.')).toBeInTheDocument()
    const linhas = screen.getAllByRole('row').slice(1)
    expect(within(linhas[0]).getByText('Assistência técnica')).toBeInTheDocument()
    expect(within(linhas[1]).getByText('—')).toBeInTheDocument()

    await userEvent.click(within(linhas[0]).getByRole('button', { name: 'IM04' }))
    expect(aoAbrirMaquina).toHaveBeenCalledWith('IM04')
    await userEvent.click(within(linhas[0]).getByRole('button', { name: '177456' }))
    expect(aoAbrirChamado).toHaveBeenCalledWith('177456')

    await userEvent.type(screen.getByRole('searchbox'), 'fusor')
    await vi.waitFor(() => expect(pedidos.at(-1)!.url).toContain('q=fusor'))
    // "Escolher datas…" não existe aqui.
    expect(within(screen.getByRole('combobox', { name: 'Período' })).queryByRole('option', { name: 'Escolher datas…' })).not.toBeInTheDocument()
  })
})

describe('movimentação junto do resultado', () => {
  const ch = { numero: '177455', nSemin: 'EC500', status: 'Aberto', abertoEm: '2026-11-25T08:13:00', tecnico: 'Magno', contato: 'Bruno', setor: 'RH - SEAD' } as Chamado

  function Form({ podeMovimentar, inicial }: { podeMovimentar: boolean; inicial: DadosFormulario }) {
    // Estado de verdade, como na ficha: o formulário é controlado por quem o usa.
    const [dados, setDados] = useState(inicial)
    return <FormResultado chamado={ch} dados={dados} aoMudar={setDados} tecnicos={['Magno']} agora={Date.now()} aoSalvar={salvar} podeMovimentar={podeMovimentar} />
  }
  const salvar = vi.fn()

  it('a Triagem não vê a movimentação', () => {
    render(<Form podeMovimentar={false} inicial={formularioNovo(ch, Date.now())} />)
    expect(screen.queryByLabelText(/Houve movimentação/)).not.toBeInTheDocument()
  })

  it('o Técnico marca, a máquina do chamado já vem, e tudo vai no mesmo pedido', async () => {
    const { pedidos } = servidorFalso({ ...SAUDE_OK, ...LISTAS_OK, 'POST /api/chamados/177455/resultado': () => ({ corpo: { chamado: ch, avisos: [] } }) })
    const inicial = { ...formularioNovo(ch, Date.now()), anotacao: 'Troquei a máquina.' }
    render(<Form podeMovimentar inicial={inicial} />)

    await userEvent.click(screen.getByLabelText(/Houve movimentação/))
    const grupo = screen.getByRole('group', { name: 'Movimentação de equipamento' })
    expect(within(grupo).getByLabelText('Nº Semin *')).toHaveValue('EC500')
    await userEvent.selectOptions(within(grupo).getByLabelText('Foi para *'), 'Depósito da TI')
    await userEvent.type(within(grupo).getByLabelText('Motivo *'), 'Recolhido')
    await userEvent.click(screen.getByRole('button', { name: 'Salvar' }))

    await vi.waitFor(() => expect(salvar).toHaveBeenCalled())
    expect(salvar.mock.calls.at(-1)![1]).toContain('A movimentação foi registrada no Inventário.')
    expect(pedidos.find((p) => p.metodo === 'POST')!.corpo).toMatchObject({ movimentacao: { nSemin: 'EC500', destino: 'Depósito da TI', motivo: 'Recolhido' } })
  })

  it('sem marcar, não manda movimentação', async () => {
    const { pedidos } = servidorFalso({ ...SAUDE_OK, ...LISTAS_OK, 'POST /api/chamados/177455/resultado': () => ({ corpo: { chamado: ch, avisos: [] } }) })
    render(<Form podeMovimentar inicial={{ ...formularioNovo(ch, Date.now()), anotacao: 'Só olhei.' }} />)
    await userEvent.click(screen.getByRole('button', { name: 'Salvar' }))
    await vi.waitFor(() => expect(pedidos.some((p) => p.metodo === 'POST')).toBe(true))
    expect(pedidos.find((p) => p.metodo === 'POST')!.corpo).toMatchObject({ movimentacao: null })
  })
})


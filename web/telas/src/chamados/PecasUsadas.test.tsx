import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Chamado } from '../api/chamados'
import type { ItemVista } from '../api/estoque'
import { LISTAS_OK, SAUDE_OK, servidorFalso } from '../teste/servidorFalso'
import { FormResultado } from './FormResultado'
import { formularioNovo, type DadosFormulario } from './estado'

afterEach(() => vi.unstubAllGlobals())

const ch = { numero: '177456', nSemin: 'IM04', status: 'Aberto', abertoEm: '2026-11-25T08:41:00', tecnico: 'Diego', contato: 'Ana', setor: 'SEFAZ' } as Chamado
const item = (codigo: string, nome: string, quantidade: number, unidade = 'un.'): ItemVista => ({
  codigo, nome, categoria: 'Outros', unidade, ativo: true, compativeis: [], quantidade, minimo: 0, situacao: 'ok',
})
const ESTOQUE = {
  'GET /api/estoque/itens': () => ({ corpo: [item('TON-58A', 'Toner HP 58A', 3), item('CON-RJ45', 'Conector RJ45 Cat6', 0, 'pct.'), item('CAB-C6', 'Cabo Cat6', 1, 'cx.')] }),
  'GET /api/estoque/opcoes': () => ({
    corpo: { categorias: [], unidades: [], depositos: [{ nome: 'Depósito da TI', setor: 'Informática', ativo: true }], tiposSaida: [], tipos: [] },
  }),
}
const QUEM = { usuario: 'Diego', cargo: 'Técnico' }
const salvar = vi.fn()
const AGORA = Date.now()

function Form({ podeMovimentar = true, inicial }: { podeMovimentar?: boolean; inicial: DadosFormulario }) {
  const [dados, setDados] = useState(inicial)
  return (
    <FormResultado chamado={ch} dados={dados} aoMudar={setDados} tecnicos={['Diego']} agora={AGORA} aoSalvar={salvar} podeMovimentar={podeMovimentar} quem={QUEM} />
  )
}

describe('peças usadas no resultado', () => {
  it('a Triagem não vê as peças', () => {
    render(<Form podeMovimentar={false} inicial={formularioNovo(ch, Date.now())} />)
    expect(screen.queryByLabelText('Usei peças do estoque')).not.toBeInTheDocument()
  })

  it('o Técnico escolhe as peças e elas vão no mesmo pedido, com quem registra', async () => {
    const { pedidos } = servidorFalso({ ...SAUDE_OK, ...LISTAS_OK, ...ESTOQUE, 'POST /api/chamados/177456/resultado': () => ({ corpo: { chamado: ch, avisos: [] } }) })
    render(<Form inicial={{ ...formularioNovo(ch, Date.now()), anotacao: 'Troquei o toner e o cabo.' }} />)

    await userEvent.click(screen.getByLabelText('Usei peças do estoque'))
    const grupo = await screen.findByRole('group', { name: 'Peças usadas' })
    // sem saldo não dá para escolher; com um depósito só, não aparece a escolha
    expect(within(grupo).getByRole('option', { name: 'Conector RJ45 Cat6 (CON-RJ45) · 0 pct.' })).toBeDisabled()
    expect(within(grupo).queryByLabelText('Depósito *')).not.toBeInTheDocument()
    await userEvent.selectOptions(within(grupo).getByLabelText('Peça 1 *'), 'TON-58A')
    await userEvent.click(within(grupo).getByRole('button', { name: '+ Outra peça' }))
    await userEvent.selectOptions(within(grupo).getByLabelText('Peça 2 *'), 'CAB-C6')
    expect(within(grupo).getByLabelText('Quantidade (cx.) *')).toHaveValue(1)
    await userEvent.click(screen.getByRole('button', { name: 'Salvar' }))

    await vi.waitFor(() => expect(salvar).toHaveBeenCalled())
    expect(salvar.mock.calls.at(-1)![1]).toContain('As 2 peças saíram do estoque.')
    const envio = pedidos.find((p) => p.metodo === 'POST')!
    expect(envio.corpo).toMatchObject({
      pecas: [
        { codigo: 'TON-58A', deposito: null, quantidade: 1 },
        { codigo: 'CAB-C6', deposito: null, quantidade: 1 },
      ],
    })
    expect(envio.cabecalhos['x-usuario']).toBe('Diego')
    expect(envio.cabecalhos['x-cargo']).toBe('Técnico')
  })

  it('marcou e não escolheu nenhuma peça: avisa e não envia', async () => {
    const { pedidos } = servidorFalso({ ...SAUDE_OK, ...LISTAS_OK, ...ESTOQUE })
    render(<Form inicial={{ ...formularioNovo(ch, Date.now()), anotacao: 'Só olhei.' }} />)
    await userEvent.click(screen.getByLabelText('Usei peças do estoque'))
    await screen.findByRole('group', { name: 'Peças usadas' })
    await userEvent.click(screen.getByRole('button', { name: 'Salvar' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Escolha a peça usada, ou desmarque “Usei peças do estoque”.')
    expect(pedidos.some((p) => p.metodo === 'POST')).toBe(false)
  })

  it('sem saldo, mostra o erro do servidor', async () => {
    servidorFalso({
      ...SAUDE_OK, ...LISTAS_OK, ...ESTOQUE,
      'POST /api/chamados/177456/resultado': () => ({ status: 422, corpo: { erros: ['Não há saldo suficiente de Cabo Cat6 em Depósito da TI: tem 0 cx.'] } }),
    })
    render(<Form inicial={{ ...formularioNovo(ch, Date.now()), anotacao: 'Troquei o cabo.' }} />)
    await userEvent.click(screen.getByLabelText('Usei peças do estoque'))
    const grupo = await screen.findByRole('group', { name: 'Peças usadas' })
    await userEvent.selectOptions(within(grupo).getByLabelText('Peça 1 *'), 'CAB-C6')
    await userEvent.click(screen.getByRole('button', { name: 'Salvar' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Não há saldo suficiente de Cabo Cat6')
  })
})

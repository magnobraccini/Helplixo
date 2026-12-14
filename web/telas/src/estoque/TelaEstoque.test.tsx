import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Ficha, ItemVista } from '../api/estoque'
import { servidorFalso } from '../teste/servidorFalso'
import { TelaEstoque } from './TelaEstoque'

afterEach(() => vi.unstubAllGlobals())

const OPCOES = {
  categorias: ['Impressão', 'Peças'],
  unidades: ['un.', 'cx.'],
  depositos: [{ nome: 'Depósito da TI', setor: 'Informática', ativo: true }],
  tiposSaida: ['Saída para chamado', 'Saída', 'Perda ou avaria'],
  tipos: ['Saldo inicial', 'Entrada', 'Saída', 'Estorno'],
}
const ITENS: ItemVista[] = [
  { codigo: 'TON-58A', nome: 'Toner HP 58A', categoria: 'Impressão', unidade: 'un.', ativo: true, compativeis: ['HP LaserJet Pro M428'], quantidade: 3, minimo: 4, situacao: 'abaixo' },
  { codigo: 'SSD-480', nome: 'SSD SATA 480 GB', categoria: 'Peças', unidade: 'un.', ativo: true, compativeis: [], quantidade: 6, minimo: 2, situacao: 'ok' },
]
const FICHA: Ficha = {
  item: { codigo: 'TON-58A', nome: 'Toner HP 58A', categoria: 'Impressão', unidade: 'un.', compativeis: ['HP LaserJet Pro M428'], ativo: true, criadoEm: null, criadoPor: null },
  saldos: [{ deposito: 'Depósito da TI', quantidade: 3, minimo: 4, custoMedio: 389.9, valorTotal: 1169.7, situacao: 'abaixo' }],
  movimentos: [
    { id: 7, quando: '2026-12-10T09:30:00', tipo: 'Saída para chamado', codigo: 'TON-58A', item: 'Toner HP 58A', unidade: 'un.', deposito: 'Depósito da TI', quantidade: -1, valorUnitario: 389.9, outroDeposito: null, chamado: '177456', nSemin: 'IM04', estornoDe: null, estornado: false, motivo: null, quem: 'Magno', cargo: 'Técnico' },
  ],
  precos: [{ dia: '2026-12-01', fornecedor: 'HP', notaFiscal: '123', quantidade: 4, valorUnitario: 389.9 }],
}

const rotas = (extra = {}) =>
  servidorFalso({
    'GET /api/estoque/opcoes': () => ({ corpo: OPCOES }),
    'GET /api/estoque/itens': () => ({ corpo: ITENS }),
    'GET /api/estoque/avisos': () => ({ corpo: [{ codigo: 'TON-58A', nome: 'Toner HP 58A', unidade: 'un.', deposito: 'Depósito da TI', quantidade: 3, minimo: 4 }] }),
    'GET /api/estoque/itens/TON-58A': () => ({ corpo: FICHA }),
    ...extra,
  })

const tela = (cargo: string, editando = false) => {
  const aoAbrirChamado = vi.fn()
  const avisar = vi.fn()
  render(<TelaEstoque editando={editando} quem={{ usuario: 'Magno', cargo, chave: editando ? 'chave-teste' : null }} agora={Date.now()} avisar={avisar} aoAbrirChamado={aoAbrirChamado} />)
  return { aoAbrirChamado, avisar }
}

describe('Estoque', () => {
  it('lista com a situação, avisa os abaixo do mínimo e abre a ficha', async () => {
    rotas()
    const { aoAbrirChamado } = tela('Triagem')
    expect(await screen.findByText('SSD SATA 480 GB')).toBeInTheDocument()
    expect(screen.getByText('abaixo do mínimo')).toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('1 item abaixo do mínimo')
    // a Triagem só consulta
    expect(screen.queryByRole('button', { name: 'Dar saída' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Nova entrada' })).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: /TON-58A/ }))
    expect(await screen.findByText('R$ 1.169,70')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('tab', { name: 'Movimentos' }))
    const linha = screen.getAllByRole('row')[1]
    expect(within(linha).getByText('−1 un.')).toBeInTheDocument()
    await userEvent.click(within(linha).getByRole('button', { name: '177456' }))
    expect(aoAbrirChamado).toHaveBeenCalledWith('177456')
    await userEvent.click(screen.getByRole('tab', { name: 'Preços' }))
    expect(screen.getByText('01/12/2026')).toBeInTheDocument()
  })

  it('o Técnico dá saída para um chamado e o servidor recebe quem fez', async () => {
    const { pedidos } = rotas({
      'POST /api/estoque/saidas': () => ({ status: 201, corpo: { ...FICHA.movimentos[0], id: 8 } }),
    })
    const { avisar } = tela('Técnico')
    await userEvent.click(await screen.findByRole('button', { name: 'Dar saída' }))
    const form = screen.getByRole('form', { name: 'Dar saída' })
    await userEvent.type(within(form).getByLabelText('Código do item *'), 'ton-58a')
    await userEvent.type(within(form).getByLabelText('Chamado *'), '177456')
    await userEvent.click(within(form).getByRole('button', { name: 'Dar saída' }))
    const enviado = pedidos.find((p) => p.metodo === 'POST')!
    expect(enviado.corpo).toMatchObject({ tipo: 'Saída para chamado', codigo: 'TON-58A', quantidade: 1, chamado: '177456' })
    expect(enviado.cabecalhos['x-cargo']).toBe('Técnico')
    expect(avisar).toHaveBeenCalledWith('Saída registrada: 1 un. Toner HP 58A.')
  })

  it('mostra os erros do servidor no formulário', async () => {
    rotas({ 'POST /api/estoque/saidas': () => ({ status: 422, corpo: { erros: ['Não há saldo suficiente de Toner HP 58A em Depósito da TI: tem 3 un.'] } }) })
    tela('Chefe de TI')
    await userEvent.click(await screen.findByRole('button', { name: 'Dar saída' }))
    const form = screen.getByRole('form', { name: 'Dar saída' })
    await userEvent.type(within(form).getByLabelText('Código do item *'), 'TON-58A')
    await userEvent.click(within(form).getByRole('button', { name: 'Dar saída' }))
    expect(await within(form).findByRole('alert')).toHaveTextContent('Não há saldo suficiente')
  })

  it('no modo edição, o Chefe registra entrada com nota e a chave vai junto', async () => {
    const { pedidos } = rotas({ 'POST /api/estoque/entradas': () => ({ status: 201, corpo: { entrada: 1, movimentos: [FICHA.movimentos[0]] } }) })
    const { avisar } = tela('Chefe de TI', true)
    await userEvent.click(await screen.findByRole('button', { name: 'Nova entrada' }))
    const form = screen.getByRole('form', { name: 'Nova entrada' })
    await userEvent.type(within(form).getByLabelText('Fornecedor *'), 'HP')
    await userEvent.type(within(form).getByLabelText('Nota fiscal *'), '555')
    await userEvent.type(within(form).getByLabelText('Código do item'), 'ton-58a')
    await userEvent.clear(within(form).getByLabelText('Quantidade'))
    await userEvent.type(within(form).getByLabelText('Quantidade'), '2')
    await userEvent.type(within(form).getByLabelText('Valor unitário (R$)'), '1.234,50')
    expect(within(form).getByText('Total da nota: R$ 2.469,00')).toBeInTheDocument()
    await userEvent.click(within(form).getByRole('button', { name: 'Registrar entrada' }))
    const enviado = pedidos.find((p) => p.metodo === 'POST')!
    expect(enviado.corpo).toMatchObject({ origem: 'nota', fornecedor: 'HP', notaFiscal: '555', itens: [{ codigo: 'TON-58A', quantidade: 2, valorUnitario: 1234.5 }] })
    expect(enviado.cabecalhos['x-chave-edicao']).toBe('chave-teste')
    expect(avisar).toHaveBeenCalledWith('Entrada registrada: 1 item(ns).')
  })
})

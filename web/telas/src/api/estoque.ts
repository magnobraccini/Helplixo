import { pedir } from './cliente'
import { CABECALHO_CHAVE } from './edicao'

// Contrato de web/servidor/.../estoque/EstoqueController.java e EstoqueServico.java

/** Quem faz (com login, o servidor troca pelos dados da sessão), o cargo e a chave do modo edição. */
export type QuemNoEstoque = { usuario: string; cargo: string; chave: string | null }

export type Deposito = { nome: string; setor: string; ativo: boolean }
export type Opcoes = { categorias: string[]; unidades: string[]; depositos: Deposito[]; tiposSaida: string[]; tipos: string[] }

/** abaixo (do mínimo), atencao (no mínimo ou até 20% acima), ok, sem-minimo, inativo. */
export type Situacao = 'abaixo' | 'atencao' | 'ok' | 'sem-minimo' | 'inativo'

export type ItemVista = {
  codigo: string
  nome: string
  categoria: string
  unidade: string
  ativo: boolean
  compativeis: string[]
  quantidade: number
  minimo: number
  situacao: Situacao
}

export type Item = {
  codigo: string
  nome: string
  categoria: string
  unidade: string
  compativeis: string[]
  ativo: boolean
  criadoEm: string | null
  criadoPor: string | null
}

export type SaldoVista = { deposito: string; quantidade: number; minimo: number; custoMedio: number; valorTotal: number; situacao: Situacao }

export type Movimento = {
  id: number
  quando: string
  tipo: string
  codigo: string
  item: string
  unidade: string
  deposito: string
  /** Com sinal: + entrou, − saiu. */
  quantidade: number
  valorUnitario: number | null
  outroDeposito: string | null
  chamado: string | null
  nSemin: string | null
  estornoDe: number | null
  estornado: boolean
  motivo: string | null
  quem: string
  cargo: string | null
}

export type Preco = { dia: string; fornecedor: string; notaFiscal: string | null; quantidade: number; valorUnitario: number }
export type Ficha = { item: Item; saldos: SaldoVista[]; movimentos: Movimento[]; precos: Preco[] }
export type Aviso = { codigo: string; nome: string; unidade: string; deposito: string; quantidade: number; minimo: number }

export type PedidoItem = { codigo?: string; nome: string; categoria: string; unidade: string; compativeis: string[]; ativo?: boolean }
export type Linha = { codigo: string; quantidade: number; valorUnitario?: number | null }
export type PedidoEntrada = {
  origem: 'nota' | 'contrato'
  dia: string
  fornecedor: string
  notaFiscal: string
  processo: string
  contrato: string
  deposito: string | null
  itens: Linha[]
}
export type PedidoSaida = { tipo: string; codigo: string; deposito: string | null; quantidade: number; motivo: string; chamado: string }

const cabecalhos = (q: QuemNoEstoque, comChave: boolean): Record<string, string> => ({
  'Content-Type': 'application/json',
  'X-Usuario': q.usuario,
  'X-Cargo': q.cargo,
  ...(comChave && q.chave ? { [CABECALHO_CHAVE]: q.chave } : {}),
})
const enviar = (metodo: string, corpo: unknown, q: QuemNoEstoque, comChave = false): RequestInit => ({
  method: metodo,
  headers: cabecalhos(q, comChave),
  body: JSON.stringify(corpo),
})
const item = (codigo: string) => `/api/estoque/itens/${encodeURIComponent(codigo)}`

export const opcoesEstoque = () => pedir<Opcoes>('/api/estoque/opcoes')
export const listarItens = (f: { q?: string; situacao?: string; inativos?: boolean }) =>
  pedir<ItemVista[]>(`/api/estoque/itens?${new URLSearchParams({ q: f.q ?? '', situacao: f.situacao ?? '', inativos: String(!!f.inativos) })}`)
export const fichaItem = (codigo: string) => pedir<Ficha>(item(codigo))
export const listarMovimentos = (de: string, ate: string, q: string, tipo: string) =>
  pedir<Movimento[]>(`/api/estoque/movimentos?${new URLSearchParams({ de, ate, q, tipo })}`)
export const avisosEstoque = (cargo: string) => pedir<Aviso[]>('/api/estoque/avisos', { headers: { 'X-Cargo': cargo } })

export const darSaida = (p: PedidoSaida, q: QuemNoEstoque) => pedir<Movimento>('/api/estoque/saidas', enviar('POST', p, q))
export const cadastrarItem = (p: PedidoItem, q: QuemNoEstoque) => pedir<Item>('/api/estoque/itens', enviar('POST', p, q, true))
export const editarItem = (codigo: string, p: PedidoItem, q: QuemNoEstoque) => pedir<Item>(item(codigo), enviar('PUT', p, q, true))
export const definirMinimo = (codigo: string, deposito: string, minimo: number, q: QuemNoEstoque) =>
  pedir<SaldoVista>(`${item(codigo)}/minimo`, enviar('PUT', { deposito, minimo }, q, true))
export const registrarEntrada = (p: PedidoEntrada, q: QuemNoEstoque) =>
  pedir<{ entrada: number; movimentos: Movimento[] }>('/api/estoque/entradas', enviar('POST', p, q, true))
export const estornarMovimento = (id: number, motivo: string, q: QuemNoEstoque) =>
  pedir<Movimento>(`/api/estoque/movimentos/${id}/estorno`, enviar('POST', { motivo }, q, true))

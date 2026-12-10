// Cores e textos do Estoque (proposta do módulo: verde acima do mínimo, âmbar no mínimo ou até 20% acima,
// vermelho abaixo, cinza sem mínimo ou inativo). As situações vêm prontas do servidor (EstoqueServico.situacao).
import type { Cores } from '../chamados/regras'
import { ErroDaApi } from '../api/cliente'
import type { Situacao } from '../api/estoque'

const CORES: Record<Situacao, Cores> = {
  'abaixo': { fundo: 'var(--c-fdebec)', texto: 'var(--c-8a2a27)' },
  'atencao': { fundo: 'var(--c-fbf3db)', texto: 'var(--c-6b4f0e)' },
  'ok': { fundo: 'var(--c-edf3ec)', texto: 'var(--c-2f5a2b)' },
  'sem-minimo': { fundo: 'var(--c-eef1f5)', texto: 'var(--c-3f4757)' },
  'inativo': { fundo: 'var(--c-f3f5f8)', texto: 'var(--c-677085)' },
}
const ROTULOS: Record<Situacao, string> = {
  'abaixo': 'abaixo do mínimo',
  'atencao': 'no mínimo',
  'ok': 'em dia',
  'sem-minimo': 'sem mínimo',
  'inativo': 'desativado',
}

export const coresSituacao = (s: Situacao): Cores => CORES[s] ?? CORES['sem-minimo']
export const rotuloSituacao = (s: Situacao): string => ROTULOS[s] ?? s

/** Os filtros da lista, na ordem da tela. */
export const FILTROS: { valor: string; nome: string }[] = [
  { valor: '', nome: 'Todos' },
  { valor: 'abaixo', nome: 'Abaixo do mínimo' },
  { valor: 'atencao', nome: 'No mínimo' },
]

/** R$ 1.234,50 */
export const reais = (v: number | null | undefined) =>
  v === null || v === undefined ? '—' : v.toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' })

/** "+2 un." / "−1 cx." */
export const comSinal = (q: number, unidade: string) => `${q > 0 ? '+' : '−'}${Math.abs(q)} ${unidade}`

/** "2026-12-01" → "01/12/2026" (sem passar por Date, que leria em UTC e mostraria o dia anterior). */
export const diaBr = (iso: string) => iso.slice(0, 10).split('-').reverse().join('/')

/** Os erros de um pedido que falhou, prontos para a lista do formulário. */
export function errosDe(falha: unknown): string[] {
  if (falha instanceof ErroDaApi) {
    if (falha.status === 403) return ['Ligue o modo edição para fazer isto.']
    return falha.erros
  }
  return ['Não foi possível falar com o servidor. Confira se ele está no ar e tente de novo.']
}

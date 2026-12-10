import { pedir } from './cliente'

// Contrato de web/servidor/.../login/AdministracaoController.java (só administrador ativo; senão 403).

export type LinhaConta = {
  login: string
  nome: string
  cargo: string
  email: string | null
  administrador: boolean
  ativo: boolean
  /** Ainda está com senha temporária (ou nunca trocou a inicial). */
  senhaTemporaria: boolean
}

export type PedidoConta = { login: string; nome: string; cargo: string; email: string; administrador: boolean }

/** A senha temporária só vem nesta resposta: a tela mostra uma vez e esquece. */
export type ComSenha = { conta: LinhaConta; senhaTemporaria: string }

export const CARGOS = ['Triagem', 'Técnico', 'Chefe de TI'] as const

const json = (corpo: unknown): RequestInit => ({ headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(corpo) })
const conta = (login: string) => `/api/admin/usuarios/${encodeURIComponent(login)}`

export const listarContas = () => pedir<LinhaConta[]>('/api/admin/usuarios')
export const criarConta = (p: PedidoConta) => pedir<ComSenha>('/api/admin/usuarios', { method: 'POST', ...json(p) })
export const editarConta = (login: string, p: PedidoConta) => pedir<LinhaConta>(conta(login), { method: 'PUT', ...json(p) })
export const redefinirSenha = (login: string) => pedir<ComSenha>(`${conta(login)}/senha`, { method: 'POST' })
export const desativarConta = (login: string) => pedir<LinhaConta>(`${conta(login)}/desativar`, { method: 'POST' })
export const reativarConta = (login: string) => pedir<LinhaConta>(`${conta(login)}/reativar`, { method: 'POST' })

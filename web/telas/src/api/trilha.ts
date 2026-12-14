import { pedir } from './cliente'

// Contrato de web/servidor/.../trilha/TrilhaController.java (só administrador ativo; senão 403). Só leitura.

export type Evento = {
  id: number
  /** "2026-12-09T10:30:00" (hora local do servidor) */
  em: string
  quem: string
  cargo: string | null
  tipo: string
  acao: string
  objeto: string
  detalhe: string | null
}

export type PaginaTrilha = { eventos: Evento[]; mais: boolean }

export const TIPOS_TRILHA: { valor: string; nome: string }[] = [
  { valor: '', nome: 'Tudo' },
  { valor: 'usuario', nome: 'Logins (Admin)' },
  { valor: 'sessao', nome: 'Entradas e senhas' },
  { valor: 'edicao', nome: 'Modo edição' },
  { valor: 'contato', nome: 'Contatos' },
  { valor: 'calendario', nome: 'Calendário' },
  { valor: 'processo', nome: 'Processos' },
  { valor: 'anexo', nome: 'Anexos' },
  { valor: 'cadastro', nome: 'Cadastros' },
  { valor: 'estoque', nome: 'Estoque' },
]

/** Os mais novos primeiro, de 100 em 100; antes = id do último já mostrado (próxima página). */
export function buscarTrilha(f: { tipo: string; q: string; antes?: number }) {
  const p = new URLSearchParams()
  if (f.tipo) p.set('tipo', f.tipo)
  if (f.q.trim()) p.set('q', f.q.trim())
  if (f.antes) p.set('antes', String(f.antes))
  const s = p.toString()
  return pedir<PaginaTrilha>(`/api/admin/trilha${s ? `?${s}` : ''}`)
}

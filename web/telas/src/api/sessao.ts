import { pedir } from './cliente'

// Contrato de web/servidor/.../login/SessaoController.java

/** administrador: pode entrar no Helplixo Admin. trocarSenha: está com senha temporária e precisa trocar antes de usar o resto. */
export type Usuario = { login: string; nome: string; cargo: string; administrador?: boolean; trocarSenha?: boolean }
export type Sessao = { chave: string; validaAte: string; usuario: Usuario }

export const entrar = (usuario: string, senha: string) =>
  pedir<Sessao>('/api/sessao/entrar', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ usuario, senha }) })

export const sair = () => pedir<void>('/api/sessao/sair', { method: 'POST' })

/** Quem é o dono da chave (confere se a sessão guardada ainda vale). */
export const quemSou = () => pedir<Usuario>('/api/sessao')

export const trocarSenha = (atual: string, nova: string) =>
  pedir<void>('/api/sessao/senha', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ atual, nova }) })

/** Técnico e Chefe de TI: quem pode receber chamados. */
export const listarTecnicos = () => pedir<string[]>('/api/usuarios/tecnicos')

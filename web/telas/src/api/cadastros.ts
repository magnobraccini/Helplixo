import { pedir } from './cliente'

// Contrato de web/servidor/.../cadastro/CadastroController.java.

/** Só os itens ativos; locais = setores + os lugares fixos da TI (depósito e assistência). */
export type Listas = { setores: string[]; problemas: string[]; areas: string[]; ocorrencias: string[]; locais: string[] }

export type ItemCadastro = { lista: string; nome: string; ativo: boolean; ordem: number }
export type ListaAdmin = { lista: string; nome: string; itens: ItemCadastro[] }

const json = (corpo: unknown): RequestInit => ({ method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(corpo) })

export const listarCadastros = () => pedir<Listas>('/api/cadastros')

// Helplixo Admin (só administrador; senão 403). Não existe apagar nem renomear.
export const listarCadastrosAdmin = () => pedir<ListaAdmin[]>('/api/admin/cadastros')
export const adicionarCadastro = (lista: string, nome: string) => pedir<ItemCadastro>('/api/admin/cadastros', json({ lista, nome }))
export const desativarCadastro = (lista: string, nome: string) => pedir<ItemCadastro>('/api/admin/cadastros/desativar', json({ lista, nome }))
export const reativarCadastro = (lista: string, nome: string) => pedir<ItemCadastro>('/api/admin/cadastros/reativar', json({ lista, nome }))

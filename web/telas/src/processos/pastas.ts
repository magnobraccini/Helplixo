import type { NoPasta, TipoBloco } from '../api/processos'

/** As pastas da árvore numa lista, com o caminho ("Impressoras › HP"), para escolher num select. */
export function pastasEmLista(pastas: NoPasta[], antes = ''): { id: string; rotulo: string }[] {
  return pastas.flatMap((p) => {
    const rotulo = antes ? `${antes} › ${p.nome}` : p.nome
    return [{ id: p.id, rotulo }, ...pastasEmLista(p.pastas, rotulo)]
  })
}

/** Os tipos de bloco do Helplixo atual, com o nome que aparece no editor. */
export const TIPOS_BLOCO: { tipo: TipoBloco; nome: string }[] = [
  { tipo: 'HEADING', nome: 'Título' },
  { tipo: 'PARAGRAPH', nome: 'Parágrafo' },
  { tipo: 'NUMBERED_LIST', nome: 'Passos numerados' },
  { tipo: 'BULLET_LIST', nome: 'Lista' },
  { tipo: 'CODE', nome: 'Código / comando' },
  { tipo: 'INFO', nome: 'Informação' },
  { tipo: 'WARNING', nome: 'Alerta' },
  { tipo: 'NOTE', nome: 'Nota' },
  { tipo: 'LINK', nome: 'Link ou caminho de pasta' },
  { tipo: 'IMAGE', nome: 'Imagem' },
]

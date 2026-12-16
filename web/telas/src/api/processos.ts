import { pedir } from './cliente'

// Contrato de web/servidor/.../processo/ProcessoController.java, Processo.java e ProcessoEdicaoServico.java.

export type ItemProcesso = { id: string; titulo: string; atualizadoEm: string | null }
export type NoPasta = { id: string; nome: string; pastas: NoPasta[]; processos: ItemProcesso[]; total: number }
export type Arvore = { pastas: NoPasta[]; semPasta: ItemProcesso[] }

export type TipoBloco = 'PARAGRAPH' | 'HEADING' | 'BULLET_LIST' | 'NUMBERED_LIST' | 'CODE' | 'LINK' | 'IMAGE' | 'INFO' | 'WARNING' | 'NOTE'
export type Bloco = { id: string | null; tipo: TipoBloco; texto: string | null; url: string | null; negrito: boolean; italico: boolean; sublinhado: boolean }
export type Passo = { id: string | null; numero: number; titulo: string | null; descricao: string | null; resultadoEsperado: string | null; checklist: string[] | null }

export type Processo = {
  id: string
  pasta: string | null
  titulo: string
  descricao: string | null
  objetivo: string | null
  preRequisitos: string | null
  responsavel: string | null
  categoria: string | null
  tags: string[]
  passos: Passo[]
  conteudo: Bloco[]
  observacoes: string | null
  links: string[]
  criadoEm: string | null
  atualizadoEm: string | null
}

export type DetalheProcesso = { processo: Processo; caminho: string[] }
export type ItemBusca = { id: string; titulo: string; caminho: string }

export const arvoreProcessos = () => pedir<Arvore>('/api/processos/arvore')
export const buscarProcesso = (id: string) => pedir<DetalheProcesso>(`/api/processos/${encodeURIComponent(id)}`)
export const procurarProcessos = (q: string) => pedir<ItemBusca[]>(`/api/processos?${new URLSearchParams({ q })}`)

/** Um processo do histórico de quem está usando (guardado no servidor pelo login, não no computador). */
export type Recente = { id: string; titulo: string; caminho: string; em: string }

/** Avisa que a pessoa abriu o processo (entra no histórico dela). */
export const registrarAbertura = (id: string) => pedir<void>(`/api/processos/${encodeURIComponent(id)}/aberto`, { method: 'POST' })
/** Os últimos processos que a pessoa abriu, do mais recente para o mais antigo. */
export const meusRecentes = () => pedir<Recente[]>('/api/processos/recentes')

/** Um processo parecido com o chamado, com as palavras em comum. */
export type Parecido = { id: string; titulo: string; caminho: string; palavras: string[] }

/** Até 3 processos com pelo menos 2 palavras em comum com o texto (problema e descrição do chamado). */
export const processosParecidos = (texto: string) => pedir<Parecido[]>(`/api/processos/parecidos?${new URLSearchParams({ texto })}`)

// ---------- criar e editar (modo edição: a chave vai no cabeçalho; tudo fica na memória do servidor) ----------

const comChave = (chave: string | null): Record<string, string> => (chave ? { 'X-Chave-Edicao': chave } : {})

export type PedidoProcesso = {
  titulo: string
  /** null = sem pasta */
  pasta: string | null
  descricao: string
  responsavel: string
  tags: string[]
  conteudo: Pick<Bloco, 'id' | 'tipo' | 'texto' | 'url'>[]
}
export type Pasta = { id: string; pastaPai: string | null; nome: string }

export const criarPasta = (nome: string, pastaPai: string | null, chave: string | null) =>
  pedir<Pasta>('/api/processos/pastas', { method: 'POST', headers: { 'Content-Type': 'application/json', ...comChave(chave) }, body: JSON.stringify({ nome, pastaPai }) })

export const criarProcesso = (p: PedidoProcesso, chave: string | null) =>
  pedir<DetalheProcesso>('/api/processos', { method: 'POST', headers: { 'Content-Type': 'application/json', ...comChave(chave) }, body: JSON.stringify(p) })

export const editarProcesso = (id: string, p: PedidoProcesso, chave: string | null) =>
  pedir<DetalheProcesso>(`/api/processos/${encodeURIComponent(id)}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json', ...comChave(chave) },
    body: JSON.stringify(p),
  })

/** A ficha do anexo; o arquivo em si é baixado por urlDoAnexo. */
export type Anexo = { id: string; processo: string; nome: string; categoria: 'imagem' | 'documento' | 'pacote'; tamanho: number; quem: string; em: string }

export const listarAnexos = (id: string) => pedir<Anexo[]>(`/api/processos/${encodeURIComponent(id)}/anexos`)
export const urlDoAnexo = (a: Pick<Anexo, 'processo' | 'id'>) => `/api/processos/${encodeURIComponent(a.processo)}/anexos/${encodeURIComponent(a.id)}`

/** Envia um arquivo. Sem Content-Type: o navegador monta o "multipart" sozinho. */
export function anexarArquivo(id: string, arquivo: File, chave: string | null, usuario: string) {
  const corpo = new FormData()
  corpo.append('arquivo', arquivo)
  return pedir<Anexo>(`/api/processos/${encodeURIComponent(id)}/anexos`, { method: 'POST', headers: { ...comChave(chave), 'X-Usuario': usuario }, body: corpo })
}

/** Onde a tela busca a imagem de um bloco: anexo enviado pela web, ou arquivo da pasta de dados do Helplixo atual. */
export const urlDaImagem = (arquivo: string) =>
  arquivo.startsWith('/api/') ? arquivo : `/api/processos/imagem?${new URLSearchParams({ caminho: arquivo })}`

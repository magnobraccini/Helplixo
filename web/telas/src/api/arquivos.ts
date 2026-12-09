// Anexos dos chamados e das máquinas (servidor: web/servidor/.../arquivo/ArquivoController.java).
import { pedir } from './cliente'

/** De quem é o arquivo: um chamado (pelo número) ou uma máquina (pelo Nº Semin). */
export type DonoArquivo = { tipo: 'chamado'; numero: string } | { tipo: 'maquina'; nSemin: string }

/** A ficha do arquivo; o conteúdo é baixado por urlDoArquivo. */
export type Arquivo = {
  id: string
  dono: 'chamado' | 'maquina'
  donoId: string
  nome: string
  categoria: 'imagem' | 'documento' | 'pacote'
  tamanho: number
  quem: string
  em: string
}

const base = (d: DonoArquivo) =>
  d.tipo === 'chamado' ? `/api/chamados/${encodeURIComponent(d.numero)}/arquivos` : `/api/inventario/${encodeURIComponent(d.nSemin)}/arquivos`

export const listarArquivos = (d: DonoArquivo) => pedir<Arquivo[]>(base(d))
export const urlDoArquivo = (d: DonoArquivo, id: string) => `${base(d)}/${encodeURIComponent(id)}`

/** Envia o arquivo. Sem Content-Type: o navegador monta o "multipart" sozinho. cabecalhos = quem faz e, na máquina, a chave do modo edição. */
export function enviarArquivo(d: DonoArquivo, arquivo: File, cabecalhos: Record<string, string>) {
  const corpo = new FormData()
  corpo.append('arquivo', arquivo)
  return pedir<Arquivo>(base(d), { method: 'POST', headers: cabecalhos, body: corpo })
}

export const apagarArquivo = (d: DonoArquivo, id: string, cabecalhos: Record<string, string>) =>
  pedir<void>(urlDoArquivo(d, id), { method: 'DELETE', headers: cabecalhos })

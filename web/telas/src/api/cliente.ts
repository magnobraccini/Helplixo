// Um jeito só de conversar com o servidor. Erros de regra chegam como {"erros": ["..."]}
// (ver web/servidor/.../TratadorDeErros.java) e viram um ErroDaApi com a lista pronta para a tela.

export class ErroDaApi extends Error {
  readonly status: number
  readonly erros: string[]

  constructor(status: number, erros: string[]) {
    super(erros.join(' '))
    this.name = 'ErroDaApi'
    this.status = status
    this.erros = erros
  }
}

// A chave da sessão (login) vai em todo pedido. Quando o servidor responde 401, a sessão venceu ou não existe:
// quem cuida do login (Portaria) é avisado e volta para a tela de entrada.
let chaveDaSessao: string | null = null
let aoPerderSessao: (() => void) | null = null

export function usarSessao(chave: string | null, quandoPerder: (() => void) | null = null) {
  chaveDaSessao = chave
  aoPerderSessao = quandoPerder
}

export async function pedir<T>(url: string, opcoes?: RequestInit): Promise<T> {
  const cabecalhos = new Headers(opcoes?.headers)
  if (chaveDaSessao && !cabecalhos.has('Authorization')) cabecalhos.set('Authorization', `Bearer ${chaveDaSessao}`)
  const resposta = await fetch(url, { ...opcoes, headers: cabecalhos })
  if (resposta.status === 401 && chaveDaSessao && !url.startsWith('/api/sessao/entrar')) aoPerderSessao?.()
  if (!resposta.ok) {
    throw new ErroDaApi(resposta.status, await lerErros(resposta))
  }
  if (resposta.status === 204) {
    return undefined as T
  }
  return (await resposta.json()) as T
}

async function lerErros(resposta: Response): Promise<string[]> {
  try {
    const corpo = (await resposta.json()) as { erros?: unknown }
    if (Array.isArray(corpo.erros) && corpo.erros.length > 0) {
      return corpo.erros.map(String)
    }
  } catch {
    // corpo vazio ou que não é JSON: cai na mensagem genérica abaixo
  }
  return [`O servidor respondeu com erro ${resposta.status}. Tente de novo.`]
}

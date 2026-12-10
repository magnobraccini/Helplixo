import { useEffect, useState, type FormEvent } from 'react'
import { ErroDaApi } from '../api/cliente'
import {
  anexarArquivo,
  criarProcesso,
  editarProcesso,
  listarAnexos,
  urlDoAnexo,
  type Anexo,
  type DetalheProcesso,
  type NoPasta,
  type PedidoProcesso,
  type TipoBloco,
} from '../api/processos'
import { pastasEmLista, TIPOS_BLOCO } from './pastas'

// Editor de processo da web (a maquete só mostra "Novo processo (exemplo)"). Trabalha com os mesmos blocos do
// Helplixo atual. Exige o modo edição; o servidor guarda na memória até concluir os testes.

const usaUrl = (t: TipoBloco) => t === 'LINK' || t === 'IMAGE'
const ehLista = (t: TipoBloco) => t === 'NUMBERED_LIST' || t === 'BULLET_LIST'

type BlocoEditado = { chave: string; id: string | null; tipo: TipoBloco; texto: string; url: string }
/** O que abre o editor: um processo para editar, ou um rascunho novo (ex.: vindo de um chamado). */
export type Rascunho = { titulo: string; pasta: string | null; descricao: string; blocos: { tipo: TipoBloco; texto: string }[] }

type Props = {
  /** Processo existente (editar) ou null (novo). */
  existente: DetalheProcesso | null
  rascunho?: Rascunho
  pastas: NoPasta[]
  editando: boolean
  chave: string | null
  usuario: string
  aoSalvar: (d: DetalheProcesso, mensagem: string) => void
  aoCancelar: () => void
}

let contador = 0
const novaChave = () => `b${++contador}`

export function EditorProcesso({ existente, rascunho, pastas, editando, chave, usuario, aoSalvar, aoCancelar }: Props) {
  const p = existente?.processo
  const [titulo, setTitulo] = useState(p?.titulo ?? rascunho?.titulo ?? '')
  const [pasta, setPasta] = useState<string>(p?.pasta ?? rascunho?.pasta ?? '')
  const [descricao, setDescricao] = useState(p?.descricao ?? rascunho?.descricao ?? '')
  const [responsavel, setResponsavel] = useState(p?.responsavel ?? '')
  const [tags, setTags] = useState((p?.tags ?? []).join(', '))
  const [blocos, setBlocos] = useState<BlocoEditado[]>(() =>
    p
      ? p.conteudo.map((b) => ({ chave: novaChave(), id: b.id, tipo: b.tipo, texto: b.texto ?? '', url: b.url ?? '' }))
      : (rascunho?.blocos ?? [{ tipo: 'PARAGRAPH' as TipoBloco, texto: '' }]).map((b) => ({ chave: novaChave(), id: null, url: '', ...b })),
  )
  const [erros, setErros] = useState<string[]>([])
  const [enviando, setEnviando] = useState(false)
  const [anexos, setAnexos] = useState<Anexo[]>([])
  const [erroAnexo, setErroAnexo] = useState('')

  const idDoProcesso = p?.id ?? null
  useEffect(() => {
    if (!idDoProcesso) return
    let ativo = true
    listarAnexos(idDoProcesso)
      .then((l) => ativo && setAnexos(l))
      .catch(() => {})
    return () => {
      ativo = false
    }
  }, [idDoProcesso])

  const mudarBloco = (i: number, parcial: Partial<BlocoEditado>) => setBlocos((l) => l.map((b, j) => (j === i ? { ...b, ...parcial } : b)))
  const mover = (i: number, passo: -1 | 1) =>
    setBlocos((l) => {
      const j = i + passo
      if (j < 0 || j >= l.length) return l
      const c = [...l]
      ;[c[i], c[j]] = [c[j], c[i]]
      return c
    })

  const enviar = async (e: FormEvent) => {
    e.preventDefault()
    const pedido: PedidoProcesso = {
      titulo,
      pasta: pasta || null,
      descricao,
      responsavel,
      tags: tags.split(',').map((t) => t.trim()).filter(Boolean),
      conteudo: blocos.map((b) => ({ id: b.id, tipo: b.tipo, texto: b.texto, url: usaUrl(b.tipo) ? b.url : null })),
    }
    setEnviando(true)
    try {
      const d = p ? await editarProcesso(p.id, pedido, chave) : await criarProcesso(pedido, chave)
      aoSalvar(d, p ? `Processo salvo: ${d.processo.titulo}.` : `Processo criado: ${d.processo.titulo}.`)
    } catch (falha) {
      setErros(falha instanceof ErroDaApi ? falha.erros : ['Não foi possível falar com o servidor. Confira se ele está no ar e tente de novo.'])
    } finally {
      setEnviando(false)
    }
  }

  const anexar = async (arquivo: File | undefined) => {
    if (!arquivo || !p) return
    setErroAnexo('')
    try {
      const a = await anexarArquivo(p.id, arquivo, chave, usuario)
      setAnexos((l) => [...l, a])
    } catch (falha) {
      setErroAnexo(falha instanceof ErroDaApi ? falha.erros.join(' ') : 'Não foi possível enviar o arquivo.')
    }
  }

  const opcoesPasta = pastasEmLista(pastas)
  return (
    <form className="painel-processo editor-processo" onSubmit={enviar} aria-label={p ? `Editar ${p.titulo}` : 'Novo processo'} noValidate>
      <div className="processo-topo">
        <h2>{p ? 'Editar processo' : 'Novo processo'}</h2>
        <button type="button" className="dialogo-fechar" aria-label="Fechar editor" onClick={aoCancelar}>
          ×
        </button>
      </div>
      {!editando && (
        <p role="note" className="caixa-erro">
          Para salvar, ligue o modo edição em Configurações.
        </p>
      )}
      <div className="grade-campos">
        <label className="campo">
          Título *
          <input type="text" value={titulo} onChange={(e) => setTitulo(e.target.value)} placeholder="Ex.: Trocar o toner da impressora" />
        </label>
        <label className="campo">
          Pasta
          <select value={pasta} onChange={(e) => setPasta(e.target.value)}>
            <option value="">Sem pasta</option>
            {opcoesPasta.map((o) => (
              <option key={o.id} value={o.id}>
                {o.rotulo}
              </option>
            ))}
          </select>
        </label>
        <label className="campo">
          Responsável
          <input type="text" value={responsavel} onChange={(e) => setResponsavel(e.target.value)} />
        </label>
        <label className="campo">
          Tags
          <input type="text" value={tags} onChange={(e) => setTags(e.target.value)} placeholder="Separe por vírgula" />
        </label>
      </div>
      <label className="campo">
        Descrição
        <textarea rows={2} value={descricao} onChange={(e) => setDescricao(e.target.value)} placeholder="Para que serve este processo" />
      </label>

      <span className="painel-form-secao">Conteúdo</span>
      <ol className="blocos-editor">
        {blocos.map((b, i) => (
          <li key={b.chave} className="bloco-editor" aria-label={`Bloco ${i + 1}`}>
            <div className="bloco-editor-topo">
              <select aria-label={`Tipo do bloco ${i + 1}`} value={b.tipo} onChange={(e) => mudarBloco(i, { tipo: e.target.value as TipoBloco })}>
                {TIPOS_BLOCO.map((t) => (
                  <option key={t.tipo} value={t.tipo}>
                    {t.nome}
                  </option>
                ))}
              </select>
              <span className="espaco" />
              <button type="button" className="botao-leve" aria-label={`Subir o bloco ${i + 1}`} disabled={i === 0} onClick={() => mover(i, -1)}>
                ↑
              </button>
              <button type="button" className="botao-leve" aria-label={`Descer o bloco ${i + 1}`} disabled={i === blocos.length - 1} onClick={() => mover(i, 1)}>
                ↓
              </button>
              <button type="button" className="botao-leve" aria-label={`Remover o bloco ${i + 1}`} onClick={() => setBlocos((l) => l.filter((_, j) => j !== i))}>
                Remover
              </button>
            </div>
            {usaUrl(b.tipo) && (
              <input
                type="text"
                aria-label={b.tipo === 'IMAGE' ? `Imagem do bloco ${i + 1}` : `Endereço do bloco ${i + 1}`}
                value={b.url}
                onChange={(e) => mudarBloco(i, { url: e.target.value })}
                placeholder={b.tipo === 'IMAGE' ? 'Envie a imagem nos anexos e clique em "Usar no conteúdo"' : 'https://… ou \\\\servidor\\pasta'}
              />
            )}
            <textarea
              aria-label={b.tipo === 'IMAGE' ? `Legenda do bloco ${i + 1}` : `Texto do bloco ${i + 1}`}
              rows={b.tipo === 'CODE' || ehLista(b.tipo) ? 4 : 2}
              value={b.texto}
              onChange={(e) => mudarBloco(i, { texto: e.target.value })}
              placeholder={ehLista(b.tipo) ? 'Um item por linha' : b.tipo === 'IMAGE' ? 'Legenda' : b.tipo === 'LINK' ? 'Texto do link (opcional)' : ''}
            />
          </li>
        ))}
      </ol>
      <button type="button" className="botao-leve botao-novo-bloco" onClick={() => setBlocos((l) => [...l, { chave: novaChave(), id: null, tipo: 'PARAGRAPH', texto: '', url: '' }])}>
        + Bloco
      </button>

      <span className="painel-form-secao">Anexos</span>
      {p ? (
        <>
          <span className="nota-campo">Imagens até 10 MB · documentos até 25 MB · pacotes .zip, .7z, .rar até 100 MB · programas só dentro de .zip · até 200 MB por processo.</span>
          <ul className="lista-anexos">
            {anexos.map((a) => (
              <li key={a.id}>
                <a href={urlDoAnexo(a)} target="_blank" rel="noreferrer">
                  {a.nome}
                </a>{' '}
                <span className="nota-campo">{(a.tamanho / 1024 / 1024).toFixed(1).replace('.', ',')} MB</span>
                {a.categoria === 'imagem' && (
                  <button
                    type="button"
                    className="link-acao"
                    onClick={() => setBlocos((l) => [...l, { chave: novaChave(), id: null, tipo: 'IMAGE', texto: a.nome, url: urlDoAnexo(a) }])}
                  >
                    Usar no conteúdo
                  </button>
                )}
              </li>
            ))}
          </ul>
          <label className="campo">
            Enviar arquivo
            <input type="file" disabled={!editando} onChange={(e) => void anexar(e.target.files?.[0])} />
          </label>
          {erroAnexo && (
            <p role="alert" className="caixa-erro">
              {erroAnexo}
            </p>
          )}
        </>
      ) : (
        <span className="nota-campo">Salve o processo para poder anexar arquivos.</span>
      )}

      {erros.length > 0 && (
        <div role="alert" className="caixa-erro lista-erros">
          {erros.map((er) => (
            <span key={er}>• {er}</span>
          ))}
        </div>
      )}
      <div className="botoes">
        <button type="button" className="botao" onClick={aoCancelar}>
          Cancelar
        </button>
        <button type="submit" className="botao botao-principal" disabled={enviando || !editando}>
          {p ? 'Salvar' : 'Criar processo'}
        </button>
      </div>
    </form>
  )
}

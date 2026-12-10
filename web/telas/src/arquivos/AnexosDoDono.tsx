import { useEffect, useRef, useState } from 'react'
import { apagarArquivo, enviarArquivo, listarArquivos, urlDoArquivo, type Arquivo, type DonoArquivo } from '../api/arquivos'
import { ErroDaApi } from '../api/cliente'
import { fmt, instante } from '../util/datas'
import './anexos.css'

type Props = {
  dono: DonoArquivo
  /** Quem usa pode enviar agora? Se não, aparece o motivo no lugar do botão. */
  podeEnviar: boolean
  motivoSemEnvio?: string
  /** Mostra "Apagar" neste arquivo? (o servidor confere de novo) */
  podeApagar: (a: Arquivo) => boolean
  /** Quem faz (X-Usuario, X-Cargo) e, na máquina, a chave do modo edição. */
  cabecalhos: Record<string, string>
}

const tamanhoLegivel = (bytes: number) =>
  bytes >= 1024 * 1024 ? `${(bytes / 1024 / 1024).toFixed(1).replace('.', ',')} MB` : `${Math.max(1, Math.round(bytes / 1024))} KB`

const idDoDono = (d: DonoArquivo) => (d.tipo === 'chamado' ? d.numero : d.nSemin)
const montarDono = (tipo: DonoArquivo['tipo'], id: string): DonoArquivo => (tipo === 'chamado' ? { tipo, numero: id } : { tipo, nSemin: id })

/** Os arquivos de um chamado ou de uma máquina: lista, enviar e apagar. As regras (tipos, limites) ficam no servidor. */
export function AnexosDoDono(p: Props) {
  const [carga, setCarga] = useState<{ dono: string; lista: Arquivo[]; erro: string } | null>(null)
  const [enviando, setEnviando] = useState(false)
  const [erro, setErro] = useState('')
  const [apagando, setApagando] = useState<string | null>(null)
  const campo = useRef<HTMLInputElement>(null)
  const tipo = p.dono.tipo
  const idDono = idDoDono(p.dono)
  const chave = `${tipo}:${idDono}`
  const dono = p.dono

  useEffect(() => {
    let ativo = true
    listarArquivos(montarDono(tipo, idDono))
      .then((lista) => ativo && setCarga({ dono: chave, lista, erro: '' }))
      .catch((f) => ativo && setCarga({ dono: chave, lista: [], erro: f instanceof ErroDaApi ? f.erros.join(' ') : 'Não foi possível carregar os anexos.' }))
    return () => {
      ativo = false
    }
  }, [tipo, idDono, chave])

  const atual = carga?.dono === chave ? carga : null
  const lista = atual?.lista ?? []

  const enviar = async (arquivo: File | undefined) => {
    if (!arquivo) return
    setErro('')
    setEnviando(true)
    try {
      const novo = await enviarArquivo(dono, arquivo, p.cabecalhos)
      setCarga((c) => ({ dono: chave, lista: [...(c?.dono === chave ? c.lista : []), novo], erro: '' }))
    } catch (f) {
      setErro(f instanceof ErroDaApi ? f.erros.join(' ') : 'Não foi possível enviar o arquivo. Confira a conexão e tente de novo.')
    } finally {
      setEnviando(false)
      if (campo.current) campo.current.value = ''
    }
  }

  const apagar = async (a: Arquivo) => {
    setErro('')
    try {
      await apagarArquivo(dono, a.id, p.cabecalhos)
      setCarga((c) => (c ? { ...c, lista: c.lista.filter((x) => x.id !== a.id) } : c))
    } catch (f) {
      setErro(f instanceof ErroDaApi ? f.erros.join(' ') : 'Não foi possível apagar o arquivo.')
    } finally {
      setApagando(null)
    }
  }

  return (
    <section className="anexos-dono" aria-label="Anexos">
      <div className="anexos-topo">
        <h3>Anexos{lista.length > 0 && <span className="anexos-conta"> {lista.length}</span>}</h3>
        {p.podeEnviar && (
          <label className={`botao botao-anexar${enviando ? ' desligado' : ''}`}>
            {enviando ? 'Enviando…' : '+ Anexar arquivo'}
            <input ref={campo} type="file" className="anexos-campo" disabled={enviando} onChange={(e) => void enviar(e.target.files?.[0])} />
          </label>
        )}
      </div>
      {!p.podeEnviar && p.motivoSemEnvio && <p className="nota-campo">{p.motivoSemEnvio}</p>}
      {atual === null ? (
        <p className="nota-campo">Carregando anexos…</p>
      ) : atual.erro ? (
        <p role="alert" className="caixa-erro">
          {atual.erro}
        </p>
      ) : lista.length === 0 ? (
        <p className="lista-vazia">Nenhum arquivo anexado.</p>
      ) : (
        <ul className="anexos-lista">
          {lista.map((a) => (
            <li key={a.id}>
              <span className="anexos-icone" aria-hidden="true">
                {a.categoria === 'imagem' ? '🖼️' : a.categoria === 'pacote' ? '🗜️' : '📄'}
              </span>
              <span className="anexos-info">
                <a href={urlDoArquivo(dono, a.id)} target="_blank" rel="noreferrer">
                  {a.nome}
                </a>
                <span className="nota-campo">
                  {tamanhoLegivel(a.tamanho)} · {a.quem} · {fmt(instante(a.em))}
                </span>
              </span>
              {p.podeApagar(a) &&
                (apagando === a.id ? (
                  <span className="anexos-confirma">
                    Apagar de vez?
                    <button type="button" className="link-acao botao-perigo" onClick={() => void apagar(a)}>
                      Sim, apagar
                    </button>
                    <button type="button" className="link-acao" onClick={() => setApagando(null)}>
                      Não
                    </button>
                  </span>
                ) : (
                  <button type="button" className="link-acao" aria-label={`Apagar ${a.nome}`} onClick={() => setApagando(a.id)}>
                    Apagar
                  </button>
                ))}
            </li>
          ))}
        </ul>
      )}
      {p.podeEnviar && (
        <p className="nota-campo">Imagens até 10 MB · documentos até 25 MB · .zip, .7z e .rar até 100 MB · programas só dentro de .zip.</p>
      )}
      {erro && (
        <p role="alert" className="caixa-erro">
          {erro}
        </p>
      )}
    </section>
  )
}

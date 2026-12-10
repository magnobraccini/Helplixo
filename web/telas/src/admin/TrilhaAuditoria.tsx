import { useEffect, useState } from 'react'
import { ErroDaApi } from '../api/cliente'
import { buscarTrilha, TIPOS_TRILHA, type Evento } from '../api/trilha'
import { fmtData, isoHora } from '../util/datas'

const mensagemDe = (falha: unknown) =>
  falha instanceof ErroDaApi ? falha.erros.join(' ') : 'Não foi possível falar com o servidor. Confira se ele está no ar e tente de novo.'

const quando = (em: string) => {
  const d = new Date(em)
  return `${fmtData(d.getTime())} ${isoHora(d)}`
}

const nomeDoTipo = (tipo: string) => TIPOS_TRILHA.find((t) => t.valor === tipo)?.nome ?? tipo

/**
 * Trilha de auditoria (PROJECAO.md, fase 1, item 2): quem fez o quê e quando. Só leitura, de 100 em 100.
 * O filtro espera a pessoa parar de digitar antes de perguntar ao servidor.
 */
export function TrilhaAuditoria() {
  const [tipo, setTipo] = useState('')
  const [busca, setBusca] = useState('')
  const [filtro, setFiltro] = useState({ tipo: '', q: '' })
  const [eventos, setEventos] = useState<Evento[] | null>(null)
  const [mais, setMais] = useState(false)
  const [erro, setErro] = useState('')

  useEffect(() => {
    const espera = setTimeout(() => setFiltro({ tipo, q: busca }), 300)
    return () => clearTimeout(espera)
  }, [tipo, busca])

  useEffect(() => {
    let ativo = true
    buscarTrilha(filtro)
      .then((p) => {
        if (!ativo) return
        setEventos(p.eventos)
        setMais(p.mais)
        setErro('')
      })
      .catch((f) => ativo && setErro(mensagemDe(f)))
    return () => {
      ativo = false
    }
  }, [filtro])

  const carregarMais = async () => {
    const ultimo = eventos?.at(-1)
    if (!ultimo) return
    try {
      const p = await buscarTrilha({ ...filtro, antes: ultimo.id })
      setEventos((atuais) => [...(atuais ?? []), ...p.eventos])
      setMais(p.mais)
    } catch (f) {
      setErro(mensagemDe(f))
    }
  }

  return (
    <>
      <p className="admin-ajuda">
        Só leitura: ninguém altera nem apaga a trilha, nem o administrador. O andamento dos chamados e o histórico das máquinas ficam nas próprias
        fichas.
      </p>
      <div className="admin-barra">
        <input
          type="search"
          className="admin-busca"
          aria-label="Procurar na trilha"
          placeholder="Procurar por pessoa, ação, login, chamado, arquivo…"
          value={busca}
          onChange={(e) => setBusca(e.target.value)}
        />
        <label className="admin-marcar">
          Assunto
          <select value={tipo} onChange={(e) => setTipo(e.target.value)}>
            {TIPOS_TRILHA.map((t) => (
              <option key={t.valor} value={t.valor}>
                {t.nome}
              </option>
            ))}
          </select>
        </label>
      </div>

      {erro && (
        <p role="alert" className="erro">
          {erro}
        </p>
      )}
      {eventos === null && !erro && <p className="lista-vazia">Carregando…</p>}
      {eventos !== null && (
        <div className="tabela-rolagem">
          <table className="tabela-simples admin-tabela">
            <thead>
              <tr>
                <th>Quando</th>
                <th>Quem</th>
                <th>O que fez</th>
                <th>Em quê</th>
                <th>Detalhe</th>
              </tr>
            </thead>
            <tbody>
              {eventos.map((e) => (
                <tr key={e.id}>
                  <td className="admin-quando">{quando(e.em)}</td>
                  <td>
                    {e.quem}
                    {e.cargo && <span className="admin-dica admin-tipo">{e.cargo}</span>}
                  </td>
                  <td>
                    {e.acao}
                    <span className="admin-dica admin-tipo">{nomeDoTipo(e.tipo)}</span>
                  </td>
                  <td>{e.objeto}</td>
                  <td className="admin-detalhe">{e.detalhe ?? '—'}</td>
                </tr>
              ))}
              {eventos.length === 0 && (
                <tr>
                  <td colSpan={5} className="lista-vazia">
                    Nada registrado com este filtro.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      )}
      {mais && (
        <button type="button" className="botao admin-mais" onClick={() => void carregarMais()}>
          Mostrar mais antigos
        </button>
      )}
    </>
  )
}

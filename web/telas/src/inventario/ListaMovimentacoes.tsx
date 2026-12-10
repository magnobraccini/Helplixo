import { useEffect, useState } from 'react'
import { listarMovimentacoes, type LinhaMovimentacao } from '../api/inventario'
import { intervaloDoPeriodo, PERIODOS, type Periodo } from '../chamados/regras'
import { fmt, inicioDoDia, instante } from '../util/datas'

// Aba Movimentações do Inventário (maquete, linhas 1004 a 1035): período, busca e a tabela.

type Props = {
  agora: number
  aoAbrirMaquina: (nSemin: string) => void
  aoAbrirChamado: (numero: string) => void
}

/** Os períodos da lista de chamados, menos "Escolher datas…" (como na maquete). */
const PERIODOS_MOV = PERIODOS.filter((p) => p.valor !== 'custom')

type Carga = { chave: string; linhas: LinhaMovimentacao[]; erro: string }

export function ListaMovimentacoes({ agora, aoAbrirMaquina, aoAbrirChamado }: Props) {
  const [periodo, setPeriodo] = useState<Periodo>('30')
  const [busca, setBusca] = useState('')
  const [carga, setCarga] = useState<Carga>({ chave: '', linhas: [], erro: '' })

  const intervalo = intervaloDoPeriodo(periodo, '', '', inicioDoDia(agora))!
  const q = busca.trim()
  const chave = `${intervalo.de}|${intervalo.ate}|${q}`
  const carregando = carga.chave !== chave

  // Pede ao servidor só o período e a busca; espera parar de digitar.
  useEffect(() => {
    let ativo = true
    const espera = setTimeout(() => {
      listarMovimentacoes(intervalo.de, intervalo.ate, q)
        .then((linhas) => ativo && setCarga({ chave, linhas, erro: '' }))
        .catch(() => ativo && setCarga({ chave, linhas: [], erro: 'Não foi possível carregar as movimentações. Confira se o servidor está no ar.' }))
    }, 250)
    return () => {
      ativo = false
      clearTimeout(espera)
    }
  }, [chave, intervalo.de, intervalo.ate, q])

  return (
    <>
      <div className="filtros">
        <label>
          Período
          <select value={periodo} onChange={(e) => setPeriodo(e.target.value as Periodo)}>
            {PERIODOS_MOV.map((o) => (
              <option key={o.valor} value={o.valor}>
                {o.rotulo}
              </option>
            ))}
          </select>
        </label>
        <label>
          Procurar
          <input type="search" value={busca} onChange={(e) => setBusca(e.target.value)} placeholder="Nº Semin, local, motivo…" />
        </label>
      </div>
      <span role="status" className="inventario-resumo">
        {carregando ? 'Carregando movimentações…' : `${carga.linhas.length} movimentação(ões) ${intervalo.texto}.`}
      </span>
      {carga.erro && (
        <p role="alert" className="caixa-erro">
          {carga.erro}
        </p>
      )}
      <div className="tabela-rolagem">
        <table className="tabela-chamados tabela-movimentacoes">
          <thead>
            <tr>
              <th>Data e hora</th>
              <th>Nº Semin</th>
              <th>Saiu de → Foi para</th>
              <th>Motivo</th>
              <th>Chamado</th>
              <th>Técnico</th>
            </tr>
          </thead>
          <tbody>
            {carga.linhas.map(({ movimentacao: m, item }, i) => (
              <tr key={`${m.nSemin}-${m.quando}-${i}`}>
                <td className="nowrap apagado">{fmt(instante(m.quando))}</td>
                <td className="nowrap">
                  <button type="button" className="link-semin" title={`Abrir o histórico de ${m.nSemin}`} onClick={() => aoAbrirMaquina(m.nSemin)}>
                    {m.nSemin}
                  </button>
                  {item && <span className="movimentacao-item">{item}</span>}
                </td>
                <td>
                  {m.de} <span aria-label="para">→</span> <b>{m.para}</b>
                </td>
                <td className="apagado">{m.motivo}</td>
                <td>
                  {m.chamado ? (
                    <button type="button" className="botao-pequeno" onClick={() => aoAbrirChamado(m.chamado)}>
                      {m.chamado}
                    </button>
                  ) : (
                    '—'
                  )}
                </td>
                <td>{m.tecnico}</td>
              </tr>
            ))}
          </tbody>
        </table>
        {!carregando && carga.linhas.length === 0 && !carga.erro && <p className="lista-vazia">Nenhuma movimentação neste período.</p>}
      </div>
    </>
  )
}

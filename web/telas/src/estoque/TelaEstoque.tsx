import { useEffect, useState } from 'react'
import { ErroDaApi } from '../api/cliente'
import { avisosEstoque, fichaItem, listarItens, listarMovimentos, opcoesEstoque, type Aviso, type Ficha, type ItemVista, type Movimento, type Opcoes, type QuemNoEstoque } from '../api/estoque'
import { intervaloDoPeriodo, PERIODOS, type Periodo } from '../chamados/regras'
import { CabecalhoPagina } from '../leiaute/CabecalhoPagina'
import { inicioDoDia } from '../util/datas'
import { FichaItem, TabelaMovimentos } from './FichaItem'
import { FormEntrada } from './FormEntrada'
import { FormItem } from './FormItem'
import { FormSaida } from './FormSaida'
import { coresSituacao, FILTROS, rotuloSituacao } from './regras'
import '../chamados/chamados.css'
import '../inventario/inventario.css'
import './estoque.css'

type Props = {
  editando: boolean
  quem: QuemNoEstoque
  agora: number
  avisar: (mensagem: string) => void
  aoAbrirChamado: (numero: string) => void
  /** Item que já abre com a ficha (busca, sino, Início). */
  itemInicial?: string | null
}

type Painel = 'nenhum' | 'novo' | 'entrada' | 'saida'
type Carga<T> = { chave: string; dados: T | null; erro: string }

const SEM_OPCOES: Opcoes = { categorias: [], unidades: [], depositos: [], tiposSaida: [], tipos: [] }
const PERIODOS_MOV = PERIODOS.filter((p) => p.valor !== 'custom')

/**
 * Estoque (proposta do módulo): o que se conta em unidades. Itens (busca, situação pelo mínimo, ficha) e Movimentos (período).
 * Dar saída: Técnico e Chefe de TI. Novo item, entrada, mínimo e estorno: modo edição (o servidor confere o cargo).
 */
export function TelaEstoque({ editando, quem, agora, avisar, aoAbrirChamado, itemInicial = null }: Props) {
  const [visao, setVisao] = useState<'itens' | 'movimentos'>('itens')
  const [aberto, setAberto] = useState<string | null>(itemInicial)
  const [painel, setPainel] = useState<Painel>('nenhum')
  const [termo, setTermo] = useState('')
  const [situacao, setSituacao] = useState('')
  const [recarga, setRecarga] = useState(0)
  const [opcoes, setOpcoes] = useState<Opcoes>(SEM_OPCOES)
  const [avisos, setAvisos] = useState<Aviso[]>([])
  const [lista, setLista] = useState<Carga<ItemVista[]>>({ chave: '', dados: null, erro: '' })
  const [ficha, setFicha] = useState<Carga<Ficha>>({ chave: '', dados: null, erro: '' })

  const podeMovimentar = quem.cargo === 'Técnico' || quem.cargo === 'Chefe de TI'
  const ehChefe = quem.cargo === 'Chefe de TI'

  useEffect(() => {
    opcoesEstoque()
      .then(setOpcoes)
      .catch(() => {})
  }, [])

  useEffect(() => {
    let ativo = true
    avisosEstoque(quem.cargo)
      .then((a) => ativo && setAvisos(a))
      .catch(() => {})
    return () => {
      ativo = false
    }
  }, [quem.cargo, recarga])

  const q = termo.trim()
  const chaveLista = `${q}|${situacao}|${recarga}`
  useEffect(() => {
    let ativo = true
    const espera = window.setTimeout(() => {
      listarItens({ q, situacao })
        .then((dados) => ativo && setLista({ chave: chaveLista, dados, erro: '' }))
        .catch(() => ativo && setLista({ chave: chaveLista, dados: null, erro: 'Não foi possível carregar o estoque. Confira se o servidor está no ar.' }))
    }, 200)
    return () => {
      ativo = false
      window.clearTimeout(espera)
    }
  }, [chaveLista, q, situacao])

  const chaveFicha = `${aberto}|${recarga}`
  useEffect(() => {
    if (!aberto) return
    let ativo = true
    fichaItem(aberto)
      .then((dados) => ativo && setFicha({ chave: chaveFicha, dados, erro: '' }))
      .catch((falha) => {
        if (!ativo) return
        const erro = falha instanceof ErroDaApi && falha.status === 404 ? `O item ${aberto} não existe.` : 'Não foi possível abrir o item.'
        setFicha({ chave: chaveFicha, dados: null, erro })
      })
    return () => {
      ativo = false
    }
  }, [aberto, chaveFicha])

  const depoisDeMudar = (mensagem: string) => {
    setPainel('nenhum')
    setRecarga((n) => n + 1)
    avisar(mensagem)
  }

  if (aberto) {
    const f = ficha.chave === chaveFicha || ficha.dados?.item.codigo === aberto ? ficha.dados : null
    return (
      <>
        <CabecalhoPagina
          titulo={f ? `${f.item.codigo} · ${f.item.nome}` : aberto}
          subtitulo={f ? `${f.saldos.reduce((s, x) => s + x.quantidade, 0)} ${f.item.unidade} em estoque` : ficha.erro || 'Carregando…'}
        />
        {f ? (
          <FichaItem
            key={aberto}
            ficha={f}
            opcoes={opcoes}
            quem={quem}
            editando={editando}
            podeMovimentar={podeMovimentar}
            ehChefe={ehChefe}
            aoVoltar={() => setAberto(null)}
            aoAbrirChamado={aoAbrirChamado}
            aoMudar={depoisDeMudar}
          />
        ) : (
          <button type="button" className="link-voltar" onClick={() => setAberto(null)}>
            ← Voltar para o Estoque
          </button>
        )}
      </>
    )
  }

  const atual = lista.chave === chaveLista ? lista : null
  return (
    <>
      <CabecalhoPagina titulo="Estoque" subtitulo="Toner, peças, cabos e periféricos: o que se conta em unidades." />
      <div className="ficha-barra">
        <div role="tablist" aria-label="Estoque" className="abas-pilula">
          {(
            [
              ['itens', 'Itens'],
              ['movimentos', 'Movimentos'],
            ] as const
          ).map(([chave, nome]) => (
            <button key={chave} type="button" role="tab" aria-selected={visao === chave} onClick={() => setVisao(chave)}>
              {nome}
            </button>
          ))}
        </div>
        <span className="espaco" />
        {editando && ehChefe && (
          <>
            <button type="button" className="botao-edicao" onClick={() => setPainel('novo')}>
              Novo item
            </button>
            <button type="button" className="botao-edicao" onClick={() => setPainel('entrada')}>
              Nova entrada
            </button>
          </>
        )}
        {podeMovimentar && (
          <button type="button" className="botao-contorno" onClick={() => setPainel('saida')}>
            Dar saída
          </button>
        )}
      </div>

      {painel === 'novo' && (
        <FormItem
          opcoes={opcoes}
          quem={quem}
          aoSalvar={(item, mensagem) => {
            depoisDeMudar(mensagem)
            setAberto(item.codigo)
          }}
          aoCancelar={() => setPainel('nenhum')}
        />
      )}
      {painel === 'entrada' && <FormEntrada agora={agora} quem={quem} aoSalvar={depoisDeMudar} aoCancelar={() => setPainel('nenhum')} />}
      {painel === 'saida' && (
        <FormSaida
          tiposSaida={opcoes.tiposSaida}
          quem={quem}
          aoSalvar={(m) => depoisDeMudar(`Saída registrada: ${Math.abs(m.quantidade)} ${m.unidade} ${m.item}.`)}
          aoCancelar={() => setPainel('nenhum')}
        />
      )}

      {avisos.length > 0 && (
        <div className="avisos-estoque" role="status">
          <b>
            {avisos.length} {avisos.length === 1 ? 'item abaixo do mínimo' : 'itens abaixo do mínimo'}:
          </b>
          {avisos.map((a) => (
            <button key={`${a.codigo}-${a.deposito}`} type="button" className="botao-pequeno" onClick={() => setAberto(a.codigo)}>
              {a.nome} ({a.quantidade}/{a.minimo} {a.unidade})
            </button>
          ))}
        </div>
      )}

      {visao === 'movimentos' && (
        <ListaMovimentosEstoque
          key={recarga}
          agora={agora}
          quem={quem}
          podeEstornar={editando && podeMovimentar}
          aoAbrirItem={setAberto}
          aoAbrirChamado={aoAbrirChamado}
          aoMudar={depoisDeMudar}
          tipos={opcoes.tipos}
        />
      )}

      {visao === 'itens' && (
        <>
          <div className="filtros">
            <label className="campo-largo">
              Procurar
              <input type="search" aria-label="Procurar item" value={termo} onChange={(e) => setTermo(e.target.value)} placeholder="Código, nome ou modelo compatível" />
            </label>
            <label>
              Situação
              <select value={situacao} onChange={(e) => setSituacao(e.target.value)}>
                {FILTROS.map((x) => (
                  <option key={x.valor} value={x.valor}>
                    {x.nome}
                  </option>
                ))}
              </select>
            </label>
          </div>
          {!atual && <span className="inventario-resumo">Carregando…</span>}
          {atual?.erro && (
            <p role="alert" className="caixa-erro">
              {atual.erro}
            </p>
          )}
          {atual?.dados && (
            <div className="lista-maquinas">
              {atual.dados.map((i) => {
                const cores = coresSituacao(i.situacao)
                return (
                  <button key={i.codigo} type="button" className="item-maquina" onClick={() => setAberto(i.codigo)}>
                    <b className="item-maquina-codigo">{i.codigo}</b>
                    <span className="item-maquina-meio">
                      <span className="item-maquina-titulo">{i.nome}</span>
                      <span className="item-maquina-sub">
                        {i.categoria}
                        {i.compativeis.length > 0 && ` · serve em ${i.compativeis.join(', ')}`}
                        {i.minimo > 0 && ` · mínimo ${i.minimo} ${i.unidade}`}
                      </span>
                    </span>
                    <span className="item-maquina-selos">
                      <span className="item-estoque-qtd">
                        {i.quantidade} {i.unidade}
                      </span>
                      <span className="pilula-status" style={{ background: cores.fundo, color: cores.texto }}>
                        {rotuloSituacao(i.situacao)}
                      </span>
                    </span>
                  </button>
                )
              })}
              {atual.dados.length === 0 && <p className="lista-vazia">Nenhum item encontrado.</p>}
            </div>
          )}
        </>
      )}
    </>
  )
}

type PropsLista = {
  agora: number
  quem: QuemNoEstoque
  podeEstornar: boolean
  tipos: string[]
  aoAbrirItem: (codigo: string) => void
  aoAbrirChamado: (numero: string) => void
  aoMudar: (mensagem: string) => void
}

function ListaMovimentosEstoque({ agora, quem, podeEstornar, tipos, aoAbrirItem, aoAbrirChamado, aoMudar }: PropsLista) {
  const [periodo, setPeriodo] = useState<Periodo>('30')
  const [tipo, setTipo] = useState('')
  const [busca, setBusca] = useState('')
  const [carga, setCarga] = useState<Carga<Movimento[]>>({ chave: '', dados: null, erro: '' })
  const intervalo = intervaloDoPeriodo(periodo, '', '', inicioDoDia(agora))!
  const q = busca.trim()
  const chave = `${intervalo.de}|${intervalo.ate}|${q}|${tipo}`

  useEffect(() => {
    let ativo = true
    const espera = window.setTimeout(() => {
      listarMovimentos(intervalo.de, intervalo.ate, q, tipo)
        .then((dados) => ativo && setCarga({ chave, dados, erro: '' }))
        .catch(() => ativo && setCarga({ chave, dados: null, erro: 'Não foi possível carregar os movimentos. Confira se o servidor está no ar.' }))
    }, 250)
    return () => {
      ativo = false
      window.clearTimeout(espera)
    }
  }, [chave, intervalo.de, intervalo.ate, q, tipo])

  const carregando = carga.chave !== chave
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
          Tipo
          <select value={tipo} onChange={(e) => setTipo(e.target.value)}>
            <option value="">Todos</option>
            {tipos.map((t) => (
              <option key={t}>{t}</option>
            ))}
          </select>
        </label>
        <label>
          Procurar
          <input type="search" value={busca} onChange={(e) => setBusca(e.target.value)} placeholder="Item, quem, motivo, Nº Semin…" />
        </label>
      </div>
      <span role="status" className="inventario-resumo">
        {carregando ? 'Carregando movimentos…' : `${carga.dados?.length ?? 0} movimento(s) ${intervalo.texto}.`}
      </span>
      {carga.erro && (
        <p role="alert" className="caixa-erro">
          {carga.erro}
        </p>
      )}
      {!carregando && carga.dados && (
        <TabelaMovimentos
          movimentos={carga.dados}
          quem={quem}
          podeEstornar={podeEstornar}
          mostrarItem
          aoAbrirItem={aoAbrirItem}
          aoAbrirChamado={aoAbrirChamado}
          aoMudar={aoMudar}
        />
      )}
    </>
  )
}

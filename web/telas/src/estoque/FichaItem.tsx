import { useState } from 'react'
import { definirMinimo, estornarMovimento, type Ficha, type Movimento, type Opcoes, type QuemNoEstoque } from '../api/estoque'
import { fmt, instante } from '../util/datas'
import { Erros } from './Erros'
import { FormItem } from './FormItem'
import { FormSaida } from './FormSaida'
import { comSinal, coresSituacao, diaBr, errosDe, reais, rotuloSituacao } from './regras'

export type AbaItem = 'saldos' | 'movimentos' | 'precos'

type Props = {
  ficha: Ficha
  opcoes: Opcoes
  quem: QuemNoEstoque
  editando: boolean
  podeMovimentar: boolean
  ehChefe: boolean
  aoVoltar: () => void
  aoAbrirChamado: (numero: string) => void
  aoMudar: (mensagem: string) => void
}

/** Ficha do item: saldos por depósito (com o mínimo), movimentos (com estorno) e histórico de preços. */
export function FichaItem({ ficha, opcoes, quem, editando, podeMovimentar, ehChefe, aoVoltar, aoAbrirChamado, aoMudar }: Props) {
  const [aba, setAba] = useState<AbaItem>('saldos')
  const [painel, setPainel] = useState<'nenhum' | 'saida' | 'editar'>('nenhum')
  const { item } = ficha

  return (
    <>
      <div className="ficha-barra">
        <button type="button" className="link-voltar" onClick={aoVoltar}>
          ← Voltar para o Estoque
        </button>
        <span className="espaco" />
        {editando && ehChefe && (
          <button type="button" className="botao-edicao" onClick={() => setPainel('editar')}>
            Editar item
          </button>
        )}
        {podeMovimentar && item.ativo && (
          <button type="button" className="botao-contorno" onClick={() => setPainel('saida')}>
            Dar saída
          </button>
        )}
      </div>

      {painel === 'saida' && (
        <FormSaida
          codigo={item.codigo}
          tiposSaida={opcoes.tiposSaida}
          quem={quem}
          aoSalvar={(m) => {
            setPainel('nenhum')
            aoMudar(`Saída registrada: ${Math.abs(m.quantidade)} ${m.unidade} ${m.item}.`)
          }}
          aoCancelar={() => setPainel('nenhum')}
        />
      )}
      {painel === 'editar' && (
        <FormItem
          item={item}
          opcoes={opcoes}
          quem={quem}
          aoSalvar={(_, mensagem) => {
            setPainel('nenhum')
            aoMudar(mensagem)
          }}
          aoCancelar={() => setPainel('nenhum')}
        />
      )}

      <div className="estoque-dados">
        <span>
          <b>Categoria:</b> {item.categoria}
        </span>
        <span>
          <b>Unidade:</b> {item.unidade}
        </span>
        <span>
          <b>Compatível com:</b> {item.compativeis.length ? item.compativeis.join(', ') : '—'}
        </span>
        {!item.ativo && <span className="pilula-status" style={{ background: coresSituacao('inativo').fundo, color: coresSituacao('inativo').texto }}>desativado</span>}
      </div>

      <div role="tablist" aria-label="Ficha do item" className="abas-pilula">
        {(
          [
            ['saldos', 'Saldos'],
            ['movimentos', 'Movimentos'],
            ['precos', 'Preços'],
          ] as const
        ).map(([chave, nome]) => (
          <button key={chave} type="button" role="tab" aria-selected={aba === chave} onClick={() => setAba(chave)}>
            {nome}
          </button>
        ))}
      </div>

      {aba === 'saldos' && <Saldos ficha={ficha} quem={quem} podeMudarMinimo={editando && ehChefe} aoMudar={aoMudar} />}
      {aba === 'movimentos' && (
        <TabelaMovimentos movimentos={ficha.movimentos} quem={quem} podeEstornar={editando && podeMovimentar} aoAbrirChamado={aoAbrirChamado} aoMudar={aoMudar} />
      )}
      {aba === 'precos' && (
        <div className="tabela-rolagem">
          <table className="tabela-chamados tabela-estoque">
            <thead>
              <tr>
                <th>Dia</th>
                <th>Fornecedor</th>
                <th>Nota fiscal</th>
                <th>Quantidade</th>
                <th>Valor unitário</th>
              </tr>
            </thead>
            <tbody>
              {ficha.precos.map((p, i) => (
                <tr key={i}>
                  <td className="nowrap">{diaBr(p.dia)}</td>
                  <td>{p.fornecedor}</td>
                  <td>{p.notaFiscal ?? '—'}</td>
                  <td>
                    {p.quantidade} {item.unidade}
                  </td>
                  <td>{reais(p.valorUnitario)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          {ficha.precos.length === 0 && <p className="lista-vazia">Nenhuma entrada com valor ainda.</p>}
          {ficha.saldos.length > 0 && (
            <span className="inventario-resumo">Custo médio hoje: {ficha.saldos.map((s) => `${reais(s.custoMedio)} (${s.deposito})`).join(' · ')}</span>
          )}
        </div>
      )}
    </>
  )
}

function Saldos({ ficha, quem, podeMudarMinimo, aoMudar }: { ficha: Ficha; quem: QuemNoEstoque; podeMudarMinimo: boolean; aoMudar: (m: string) => void }) {
  const [mudando, setMudando] = useState<{ deposito: string; valor: string } | null>(null)
  const [erros, setErros] = useState<string[]>([])
  const salvar = async () => {
    if (!mudando) return
    try {
      await definirMinimo(ficha.item.codigo, mudando.deposito, Number(mudando.valor), quem)
      setMudando(null)
      aoMudar(`Mínimo de ${ficha.item.codigo} em ${mudando.deposito}: ${mudando.valor} ${ficha.item.unidade}`)
    } catch (falha) {
      setErros(errosDe(falha))
    }
  }
  return (
    <div className="tabela-rolagem">
      <table className="tabela-chamados tabela-estoque">
        <thead>
          <tr>
            <th>Depósito</th>
            <th>Saldo</th>
            <th>Mínimo</th>
            <th>Situação</th>
            <th>Custo médio</th>
            <th>Valor em estoque</th>
          </tr>
        </thead>
        <tbody>
          {ficha.saldos.map((s) => {
            const cores = coresSituacao(s.situacao)
            return (
              <tr key={s.deposito}>
                <td>{s.deposito}</td>
                <td>
                  <b>
                    {s.quantidade} {ficha.item.unidade}
                  </b>
                </td>
                <td>
                  {mudando?.deposito === s.deposito ? (
                    <span className="minimo-edicao">
                      <input type="number" min={0} aria-label="Novo mínimo" value={mudando.valor} onChange={(e) => setMudando({ ...mudando, valor: e.target.value })} />
                      <button type="button" className="botao-pequeno botao-pequeno-principal" onClick={salvar}>
                        Salvar
                      </button>
                      <button type="button" className="botao-pequeno" onClick={() => setMudando(null)}>
                        Cancelar
                      </button>
                    </span>
                  ) : (
                    <>
                      {s.minimo} {ficha.item.unidade}
                      {podeMudarMinimo && (
                        <button type="button" className="botao-pequeno" onClick={() => setMudando({ deposito: s.deposito, valor: String(s.minimo) })}>
                          Mudar
                        </button>
                      )}
                    </>
                  )}
                </td>
                <td>
                  <span className="pilula-status" style={{ background: cores.fundo, color: cores.texto }}>
                    {rotuloSituacao(s.situacao)}
                  </span>
                </td>
                <td>{reais(s.custoMedio)}</td>
                <td>{reais(s.valorTotal)}</td>
              </tr>
            )
          })}
        </tbody>
      </table>
      {ficha.saldos.length === 0 && <p className="lista-vazia">Este item ainda não tem saldo em nenhum depósito.</p>}
      <Erros erros={erros} />
    </div>
  )
}

type PropsMovimentos = {
  movimentos: Movimento[]
  quem: QuemNoEstoque
  podeEstornar: boolean
  mostrarItem?: boolean
  aoAbrirChamado: (numero: string) => void
  aoAbrirItem?: (codigo: string) => void
  aoMudar?: (mensagem: string) => void
}

/** Tabela de movimentos (na ficha e na aba Movimentos). O estorno pede o motivo na própria linha. */
export function TabelaMovimentos({ movimentos, quem, podeEstornar, mostrarItem, aoAbrirChamado, aoAbrirItem, aoMudar }: PropsMovimentos) {
  const [estornando, setEstornando] = useState<{ id: number; motivo: string } | null>(null)
  const [erros, setErros] = useState<string[]>([])
  const estornar = async () => {
    if (!estornando) return
    try {
      await estornarMovimento(estornando.id, estornando.motivo, quem)
      setEstornando(null)
      setErros([])
      aoMudar?.(`Movimento ${estornando.id} estornado.`)
    } catch (falha) {
      setErros(errosDe(falha))
    }
  }
  const podeNeste = (m: Movimento) => podeEstornar && !m.estornado && m.tipo !== 'Estorno' && m.tipo !== 'Transferência'
  return (
    <div className="tabela-rolagem">
      <table className="tabela-chamados tabela-estoque">
        <thead>
          <tr>
            <th>Data e hora</th>
            {mostrarItem && <th>Item</th>}
            <th>Tipo</th>
            <th>Quantidade</th>
            <th>Depósito</th>
            <th>Chamado</th>
            <th>Motivo</th>
            <th>Quem</th>
            {podeEstornar && <th />}
          </tr>
        </thead>
        <tbody>
          {movimentos.map((m) => (
            <tr key={m.id} className={m.estornado ? 'movimento-estornado' : undefined}>
              <td className="nowrap apagado">{fmt(instante(m.quando))}</td>
              {mostrarItem && (
                <td>
                  <button type="button" className="link-semin" onClick={() => aoAbrirItem?.(m.codigo)}>
                    {m.codigo}
                  </button>{' '}
                  <span className="movimentacao-item">{m.item}</span>
                </td>
              )}
              <td>
                {m.tipo}
                {m.estornado && <span className="estoque-nota"> (estornado)</span>}
                {m.estornoDe && <span className="estoque-nota"> do nº {m.estornoDe}</span>}
              </td>
              <td className={m.quantidade > 0 ? 'qtd-entra' : 'qtd-sai'}>{comSinal(m.quantidade, m.unidade)}</td>
              <td>
                {m.deposito}
                {m.outroDeposito && <span className="estoque-nota"> {m.quantidade > 0 ? `← ${m.outroDeposito}` : `→ ${m.outroDeposito}`}</span>}
              </td>
              <td>
                {m.chamado ? (
                  <button type="button" className="botao-pequeno" onClick={() => aoAbrirChamado(m.chamado!)}>
                    {m.chamado}
                  </button>
                ) : (
                  '—'
                )}
                {m.nSemin && <span className="estoque-nota"> {m.nSemin}</span>}
              </td>
              <td className="apagado">{m.motivo ?? '—'}</td>
              <td>{m.quem}</td>
              {podeEstornar && (
                <td className="nowrap">
                  {estornando?.id === m.id ? (
                    <span className="minimo-edicao">
                      <input type="text" aria-label="Motivo do estorno" placeholder="Motivo" value={estornando.motivo} onChange={(e) => setEstornando({ id: m.id, motivo: e.target.value })} />
                      <button type="button" className="botao-pequeno botao-pequeno-principal" onClick={estornar}>
                        Estornar
                      </button>
                      <button type="button" className="botao-pequeno" onClick={() => setEstornando(null)}>
                        Cancelar
                      </button>
                    </span>
                  ) : (
                    podeNeste(m) && (
                      <button type="button" className="botao-pequeno" onClick={() => setEstornando({ id: m.id, motivo: '' })}>
                        Estornar
                      </button>
                    )
                  )}
                </td>
              )}
            </tr>
          ))}
        </tbody>
      </table>
      {movimentos.length === 0 && <p className="lista-vazia">Nenhum movimento.</p>}
      <Erros erros={erros} />
    </div>
  )
}

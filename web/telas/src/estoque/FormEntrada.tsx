import { useState, type FormEvent } from 'react'
import { registrarEntrada, type QuemNoEstoque } from '../api/estoque'
import { isoData } from '../util/datas'
import { Erros } from './Erros'
import { errosDe, reais } from './regras'

type Props = {
  agora: number
  quem: QuemNoEstoque
  aoSalvar: (mensagem: string) => void
  aoCancelar: () => void
}

type LinhaTela = { codigo: string; quantidade: string; valor: string }
const linhaVazia = (): LinhaTela => ({ codigo: '', quantidade: '1', valor: '' })

/** "12,50" ou "12.50" → 12.5 (vazio = null). */
const lerValor = (v: string) => {
  const t = v.trim().replace(/\./g, '').replace(',', '.')
  return t === '' ? null : Number(v.includes(',') ? t : v.trim())
}

/**
 * Nova entrada (modo edição, Chefe de TI): com nota fiscal (compra, com valor) ou por contrato
 * (a reserva de toner do contrato de impressão, sem nota nem valor). Confere o total antes de salvar.
 */
export function FormEntrada({ agora, quem, aoSalvar, aoCancelar }: Props) {
  const [f, setF] = useState({ origem: 'nota' as 'nota' | 'contrato', dia: isoData(new Date(agora)), fornecedor: '', notaFiscal: '', processo: '', contrato: '' })
  const [linhas, setLinhas] = useState<LinhaTela[]>([linhaVazia()])
  const [erros, setErros] = useState<string[]>([])
  const [enviando, setEnviando] = useState(false)
  const nota = f.origem === 'nota'
  const mudar = (parcial: Partial<typeof f>) => {
    setErros([])
    setF((x) => ({ ...x, ...parcial }))
  }
  const mudarLinha = (i: number, parcial: Partial<LinhaTela>) => {
    setErros([])
    setLinhas((ls) => ls.map((l, j) => (j === i ? { ...l, ...parcial } : l)))
  }
  const total = linhas.reduce((soma, l) => soma + (Number(l.quantidade) || 0) * (lerValor(l.valor) ?? 0), 0)

  const enviar = async (e: FormEvent) => {
    e.preventDefault()
    setEnviando(true)
    try {
      const r = await registrarEntrada(
        {
          ...f,
          deposito: null,
          itens: linhas.map((l) => ({ codigo: l.codigo.trim(), quantidade: Number(l.quantidade), valorUnitario: nota ? lerValor(l.valor) : null })),
        },
        quem,
      )
      aoSalvar(`Entrada registrada: ${r.movimentos.length} item(ns).`)
    } catch (falha) {
      setErros(errosDe(falha))
    } finally {
      setEnviando(false)
    }
  }

  return (
    <form className="painel-form" onSubmit={enviar} aria-label="Nova entrada">
      <div className="painel-form-topo">
        <h2>Nova entrada</h2>
        <span className="selo-edicao">modo edição</span>
      </div>
      <div className="grade-campos">
        <label className="campo">
          Origem *
          <select value={f.origem} onChange={(e) => mudar({ origem: e.target.value as 'nota' | 'contrato' })}>
            <option value="nota">Nota fiscal (compra)</option>
            <option value="contrato">Contrato (sem nota)</option>
          </select>
        </label>
        <label className="campo">
          Dia *
          <input type="date" value={f.dia} onChange={(e) => mudar({ dia: e.target.value })} />
        </label>
        <label className="campo">
          Fornecedor *
          <input type="text" value={f.fornecedor} onChange={(e) => mudar({ fornecedor: e.target.value })} />
        </label>
        {nota ? (
          <>
            <label className="campo">
              Nota fiscal *
              <input type="text" value={f.notaFiscal} onChange={(e) => mudar({ notaFiscal: e.target.value })} />
            </label>
            <label className="campo">
              Processo de compra
              <input type="text" value={f.processo} placeholder="Ex.: Pregão 012/2026" onChange={(e) => mudar({ processo: e.target.value })} />
            </label>
          </>
        ) : (
          <label className="campo">
            Contrato *
            <input type="text" value={f.contrato} placeholder="Ex.: 045/2025" onChange={(e) => mudar({ contrato: e.target.value })} />
          </label>
        )}
      </div>
      <span className="painel-form-secao">Itens</span>
      {linhas.map((l, i) => (
        <div key={i} className="grade-campos grade-campos-fim">
          <label className="campo">
            Código do item
            <input type="text" value={l.codigo} placeholder="Ex.: SSD-480" onChange={(e) => mudarLinha(i, { codigo: e.target.value.toUpperCase() })} />
          </label>
          <label className="campo">
            Quantidade
            <input type="number" min={1} value={l.quantidade} onChange={(e) => mudarLinha(i, { quantidade: e.target.value })} />
          </label>
          {nota && (
            <label className="campo">
              Valor unitário (R$)
              <input type="text" inputMode="decimal" value={l.valor} placeholder="0,00" onChange={(e) => mudarLinha(i, { valor: e.target.value })} />
            </label>
          )}
          {linhas.length > 1 && (
            <button type="button" className="botao-pequeno" onClick={() => setLinhas((ls) => ls.filter((_, j) => j !== i))}>
              Tirar
            </button>
          )}
        </div>
      ))}
      <div className="painel-form-topo">
        <button type="button" className="botao-contorno" onClick={() => setLinhas((ls) => [...ls, linhaVazia()])}>
          + Outro item
        </button>
        {nota && <span className="inventario-resumo">Total da nota: {reais(total)}</span>}
      </div>
      <Erros erros={erros} />
      <div className="botoes">
        <button type="button" className="botao" onClick={aoCancelar}>
          Cancelar
        </button>
        <button type="submit" className="botao botao-principal" disabled={enviando}>
          {enviando ? 'Registrando…' : 'Registrar entrada'}
        </button>
      </div>
    </form>
  )
}

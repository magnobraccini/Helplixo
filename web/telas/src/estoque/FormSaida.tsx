import { useState, type FormEvent } from 'react'
import { darSaida, type Movimento, type QuemNoEstoque } from '../api/estoque'
import { Erros } from './Erros'
import { errosDe } from './regras'

type Props = {
  /** Item já escolhido (vindo da ficha); vazio na lista. */
  codigo?: string
  tiposSaida: string[]
  quem: QuemNoEstoque
  aoSalvar: (m: Movimento) => void
  aoCancelar: () => void
}

/** Dar saída: para um chamado (anota as peças no andamento), consumo avulso, ou perda e avaria. Técnico e Chefe de TI. */
export function FormSaida({ codigo = '', tiposSaida, quem, aoSalvar, aoCancelar }: Props) {
  const [f, setF] = useState({ tipo: tiposSaida[0] ?? 'Saída para chamado', codigo, quantidade: '1', chamado: '', motivo: '' })
  const [erros, setErros] = useState<string[]>([])
  const [enviando, setEnviando] = useState(false)
  const mudar = (parcial: Partial<typeof f>) => {
    setErros([])
    setF((x) => ({ ...x, ...parcial }))
  }
  const paraChamado = f.tipo === 'Saída para chamado'

  const enviar = async (e: FormEvent) => {
    e.preventDefault()
    setEnviando(true)
    try {
      const m = await darSaida(
        { tipo: f.tipo, codigo: f.codigo.trim(), deposito: null, quantidade: Number(f.quantidade), motivo: f.motivo, chamado: paraChamado ? f.chamado.trim() : '' },
        quem,
      )
      aoSalvar(m)
    } catch (falha) {
      setErros(errosDe(falha))
    } finally {
      setEnviando(false)
    }
  }

  return (
    <form className="painel-form" onSubmit={enviar} aria-label="Dar saída">
      <h2>Dar saída</h2>
      <div className="grade-campos">
        <label className="campo">
          Tipo *
          <select value={f.tipo} onChange={(e) => mudar({ tipo: e.target.value })}>
            {tiposSaida.map((t) => (
              <option key={t}>{t}</option>
            ))}
          </select>
        </label>
        <label className="campo">
          Código do item *
          <input type="text" value={f.codigo} placeholder="Ex.: TON-58A" readOnly={!!codigo} onChange={(e) => mudar({ codigo: e.target.value.toUpperCase() })} />
        </label>
        <label className="campo">
          Quantidade *
          <input type="number" min={1} value={f.quantidade} onChange={(e) => mudar({ quantidade: e.target.value })} />
        </label>
        {paraChamado && (
          <label className="campo">
            Chamado *
            <input type="text" value={f.chamado} placeholder="Nº do chamado" onChange={(e) => mudar({ chamado: e.target.value })} />
          </label>
        )}
      </div>
      <label className="campo">
        {paraChamado ? 'Observação' : 'Motivo *'}
        <input
          type="text"
          value={f.motivo}
          placeholder={paraChamado ? 'Opcional' : 'Ex.: troca do mouse da recepção da SEAD'}
          onChange={(e) => mudar({ motivo: e.target.value })}
        />
      </label>
      {paraChamado && <span className="inventario-resumo">A peça entra no andamento do chamado e fica ligada à máquina dele.</span>}
      <Erros erros={erros} />
      <div className="botoes">
        <button type="button" className="botao" onClick={aoCancelar}>
          Cancelar
        </button>
        <button type="submit" className="botao botao-principal" disabled={enviando}>
          {enviando ? 'Registrando…' : 'Dar saída'}
        </button>
      </div>
    </form>
  )
}

import { useEffect, useState } from 'react'
import { listarItens, opcoesEstoque, type Deposito, type ItemVista } from '../api/estoque'
import { PECA_NOVA, type PecaUsada } from './estado'

type Props = {
  pecas: PecaUsada[]
  aoMudar: (pecas: PecaUsada[]) => void
}

/**
 * "Peças usadas" no formulário Resultado: cada linha vira uma "Saída para chamado" no Estoque,
 * gravada junto com o chamado (sem saldo, nada é gravado).
 */
export function PecasUsadas({ pecas, aoMudar }: Props) {
  const [itens, setItens] = useState<ItemVista[] | null>(null)
  const [depositos, setDepositos] = useState<Deposito[]>([])
  const [falhou, setFalhou] = useState(false)

  useEffect(() => {
    let ativo = true
    Promise.all([listarItens({}), opcoesEstoque()])
      .then(([i, o]) => {
        if (!ativo) return
        setItens(i.filter((x) => x.ativo))
        setDepositos(o.depositos.filter((d) => d.ativo))
      })
      .catch(() => ativo && setFalhou(true))
    return () => {
      ativo = false
    }
  }, [])

  const trocar = (i: number, parcial: Partial<PecaUsada>) => aoMudar(pecas.map((p, j) => (j === i ? { ...p, ...parcial } : p)))
  const tirar = (i: number) => aoMudar(pecas.length === 1 ? [PECA_NOVA] : pecas.filter((_, j) => j !== i))

  if (falhou) return <p role="alert" className="nota-campo">Não consegui carregar os itens do estoque. Tente de novo em instantes.</p>
  if (itens === null) return <p className="nota-campo">Carregando os itens do estoque…</p>

  const variosDepositos = depositos.length > 1
  return (
    <div role="group" aria-label="Peças usadas" className="caixa-movimentacao pecas-usadas">
      {pecas.map((p, i) => {
        const item = itens.find((x) => x.codigo === p.codigo)
        return (
          <div key={i} className="grade-campos peca-linha">
            <label className="campo">
              Peça {i + 1} *
              <select value={p.codigo} onChange={(e) => trocar(i, { codigo: e.target.value })}>
                <option value="">Escolha a peça…</option>
                {itens.map((x) => (
                  <option key={x.codigo} value={x.codigo} disabled={x.quantidade <= 0}>
                    {x.nome} ({x.codigo}) · {x.quantidade} {x.unidade}
                  </option>
                ))}
              </select>
            </label>
            {/* com um depósito só, o servidor usa esse (o do setor de quem registra) */}
            {variosDepositos && (
              <label className="campo">
                Depósito *
                <select value={p.deposito} onChange={(e) => trocar(i, { deposito: e.target.value })}>
                  <option value="">Escolha…</option>
                  {depositos.map((d) => (
                    <option key={d.nome} value={d.nome}>
                      {d.nome}
                    </option>
                  ))}
                </select>
              </label>
            )}
            <label className="campo">
              Quantidade{item ? ` (${item.unidade})` : ''} *
              <input type="number" min={1} step={1} inputMode="numeric" value={p.quantidade} onChange={(e) => trocar(i, { quantidade: e.target.value })} />
            </label>
            <button type="button" className="botao" onClick={() => tirar(i)} aria-label={`Tirar a peça ${i + 1}`}>
              Tirar
            </button>
          </div>
        )
      })}
      <div className="botoes">
        <button type="button" className="botao" onClick={() => aoMudar([...pecas, PECA_NOVA])}>
          + Outra peça
        </button>
        <span className="nota-campo">As peças saem do estoque junto com este registro, como “Saída para chamado”.</span>
      </div>
    </div>
  )
}

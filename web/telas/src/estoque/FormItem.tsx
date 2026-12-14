import { useState, type FormEvent } from 'react'
import { cadastrarItem, editarItem, type Item, type Opcoes, type QuemNoEstoque } from '../api/estoque'
import { Erros } from './Erros'
import { errosDe } from './regras'

type Props = {
  /** Item a editar; sem ele, é um item novo. */
  item?: Item
  opcoes: Opcoes
  quem: QuemNoEstoque
  aoSalvar: (item: Item, mensagem: string) => void
  aoCancelar: () => void
}

/** Novo item ou edição (modo edição, Chefe de TI). O código não muda; desativar só com saldo zero (o servidor confere). */
export function FormItem({ item, opcoes, quem, aoSalvar, aoCancelar }: Props) {
  const [f, setF] = useState({
    codigo: item?.codigo ?? '',
    nome: item?.nome ?? '',
    categoria: item?.categoria ?? opcoes.categorias[0] ?? '',
    unidade: item?.unidade ?? opcoes.unidades[0] ?? '',
    compativeis: (item?.compativeis ?? []).join('\n'),
    ativo: item?.ativo ?? true,
  })
  const [erros, setErros] = useState<string[]>([])
  const [enviando, setEnviando] = useState(false)
  const mudar = (parcial: Partial<typeof f>) => {
    setErros([])
    setF((x) => ({ ...x, ...parcial }))
  }

  const enviar = async (e: FormEvent) => {
    e.preventDefault()
    setEnviando(true)
    const dados = { nome: f.nome, categoria: f.categoria, unidade: f.unidade, compativeis: f.compativeis.split('\n'), ativo: f.ativo }
    try {
      const salvo = item ? await editarItem(item.codigo, dados, quem) : await cadastrarItem({ ...dados, codigo: f.codigo }, quem)
      aoSalvar(salvo, item ? `Item ${salvo.codigo} salvo.` : `Item ${salvo.codigo} cadastrado.`)
    } catch (falha) {
      setErros(errosDe(falha))
    } finally {
      setEnviando(false)
    }
  }

  return (
    <form className="painel-form" onSubmit={enviar} aria-label={item ? 'Editar item' : 'Novo item'}>
      <div className="painel-form-topo">
        <h2>{item ? `Editar ${item.codigo}` : 'Novo item'}</h2>
        <span className="selo-edicao">modo edição</span>
      </div>
      <div className="grade-campos">
        <label className="campo">
          Código *
          <input type="text" value={f.codigo} placeholder="Ex.: TON-58A" readOnly={!!item} onChange={(e) => mudar({ codigo: e.target.value.toUpperCase() })} />
        </label>
        <label className="campo">
          Nome *
          <input type="text" value={f.nome} onChange={(e) => mudar({ nome: e.target.value })} />
        </label>
        <label className="campo">
          Categoria *
          <select value={f.categoria} onChange={(e) => mudar({ categoria: e.target.value })}>
            {opcoes.categorias.map((c) => (
              <option key={c}>{c}</option>
            ))}
          </select>
        </label>
        <label className="campo">
          Unidade *
          <select value={f.unidade} onChange={(e) => mudar({ unidade: e.target.value })}>
            {opcoes.unidades.map((u) => (
              <option key={u}>{u}</option>
            ))}
          </select>
        </label>
      </div>
      <label className="campo">
        Compatível com (um modelo por linha)
        <textarea rows={3} value={f.compativeis} placeholder="Ex.: HP LaserJet Pro M428" onChange={(e) => mudar({ compativeis: e.target.value })} />
      </label>
      {item && (
        <label className="campo-check">
          <input type="checkbox" checked={f.ativo} onChange={(e) => mudar({ ativo: e.target.checked })} /> Item ativo
        </label>
      )}
      <Erros erros={erros} />
      <div className="botoes">
        <button type="button" className="botao" onClick={aoCancelar}>
          Cancelar
        </button>
        <button type="submit" className="botao botao-principal" disabled={enviando}>
          {enviando ? 'Salvando…' : 'Salvar'}
        </button>
      </div>
    </form>
  )
}

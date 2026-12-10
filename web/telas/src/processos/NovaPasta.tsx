import { useState, type FormEvent } from 'react'
import { ErroDaApi } from '../api/cliente'
import { criarPasta, type NoPasta } from '../api/processos'
import { pastasEmLista } from './pastas'

// "Nova pasta" (modo edição): nome e onde criar. Fica na memória do servidor até concluir os testes.

type Props = { pastas: NoPasta[]; chave: string | null; aoCriar: (nome: string) => void; aoCancelar: () => void }

export function NovaPasta({ pastas, chave, aoCriar, aoCancelar }: Props) {
  const [nome, setNome] = useState('')
  const [pai, setPai] = useState('')
  const [erros, setErros] = useState<string[]>([])

  const enviar = async (e: FormEvent) => {
    e.preventDefault()
    try {
      const nova = await criarPasta(nome, pai || null, chave)
      aoCriar(nova.nome)
    } catch (falha) {
      setErros(falha instanceof ErroDaApi ? falha.erros : ['Não foi possível falar com o servidor. Confira se ele está no ar e tente de novo.'])
    }
  }

  return (
    <form className="painel-processo editor-processo" onSubmit={enviar} aria-label="Nova pasta" noValidate>
      <div className="processo-topo">
        <h2>Nova pasta</h2>
        <button type="button" className="dialogo-fechar" aria-label="Fechar" onClick={aoCancelar}>
          ×
        </button>
      </div>
      <label className="campo">
        Nome *
        <input type="text" value={nome} onChange={(e) => setNome(e.target.value)} placeholder="Ex.: Periféricos" />
      </label>
      <label className="campo">
        Dentro de
        <select value={pai} onChange={(e) => setPai(e.target.value)}>
          <option value="">Nenhuma (fica na raiz)</option>
          {pastasEmLista(pastas).map((o) => (
            <option key={o.id} value={o.id}>
              {o.rotulo}
            </option>
          ))}
        </select>
      </label>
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
        <button type="submit" className="botao botao-principal">
          Criar pasta
        </button>
      </div>
    </form>
  )
}

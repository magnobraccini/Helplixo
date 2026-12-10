import { useState, type FormEvent } from 'react'
import { ErroDaApi } from '../api/cliente'
import { trocarSenha } from '../api/sessao'

/** O mesmo mínimo do servidor (SessaoServico.MINIMO_SENHA). Quem decide é o servidor; aqui só evita uma ida à toa. */
const MINIMO = 8

/**
 * Trocar a própria senha (Configurações › Sessão). Pede a atual, a nova e a repetição.
 * As senhas só ficam no estado do formulário e são apagadas ao terminar: nunca vão para o armazenamento do navegador.
 */
type Props = {
  /** Senha temporária: o formulário já vem aberto e sem Cancelar (a pessoa só usa o sistema depois de trocar). */
  obrigatoria?: boolean
  /** Chamado depois que o servidor aceitou a senha nova. */
  aoTrocar?: () => void
}

export function TrocarSenha({ obrigatoria = false, aoTrocar }: Props = {}) {
  const [aberto, setAberto] = useState(obrigatoria)
  const [atual, setAtual] = useState('')
  const [nova, setNova] = useState('')
  const [repetir, setRepetir] = useState('')
  const [erro, setErro] = useState('')
  const [feito, setFeito] = useState(false)
  const [enviando, setEnviando] = useState(false)

  const limpar = () => {
    setAtual('')
    setNova('')
    setRepetir('')
    setErro('')
  }

  const confirmar = async (e: FormEvent) => {
    e.preventDefault()
    if (!atual || !nova || !repetir) return setErro('Preencha os três campos.')
    if (nova.length < MINIMO) return setErro(`A senha nova precisa de pelo menos ${MINIMO} letras.`)
    if (nova !== repetir) return setErro('A repetição não é igual à senha nova.')
    setEnviando(true)
    try {
      await trocarSenha(atual, nova)
      limpar()
      setAberto(false)
      setFeito(true)
      aoTrocar?.()
    } catch (falha) {
      setErro(
        falha instanceof ErroDaApi
          ? falha.erros.join(' ')
          : 'Não foi possível falar com o servidor. Confira se ele está no ar e tente de novo.',
      )
    } finally {
      setEnviando(false)
    }
  }

  if (!aberto) {
    return (
      <div className="edicao-linha">
        <span className="config-ajuda">{feito ? 'Senha trocada. Use a nova na próxima entrada.' : 'Sua senha de entrada no Helplixo.'}</span>
        <button
          type="button"
          className="botao"
          onClick={() => {
            setFeito(false)
            setAberto(true)
          }}
        >
          Trocar senha
        </button>
      </div>
    )
  }

  const campo = (rotulo: string, valor: string, mudar: (v: string) => void, autoComplete: string, foco = false) => (
    <label className="campo">
      {rotulo}
      <input
        type="password"
        autoFocus={foco}
        autoComplete={autoComplete}
        value={valor}
        onChange={(e) => {
          mudar(e.target.value)
          setErro('')
        }}
      />
    </label>
  )

  return (
    <form className="trocar-senha" aria-label="Trocar senha" onSubmit={confirmar}>
      {campo(obrigatoria ? 'Senha temporária' : 'Senha atual', atual, setAtual, 'current-password', true)}
      {campo('Senha nova', nova, setNova, 'new-password')}
      {campo('Repita a senha nova', repetir, setRepetir, 'new-password')}
      {erro && (
        <span role="alert" className="erro">
          {erro}
        </span>
      )}
      <div className="botoes">
        {!obrigatoria && (
          <button
            type="button"
            className="botao"
            onClick={() => {
              limpar()
              setAberto(false)
            }}
          >
            Cancelar
          </button>
        )}
        <button type="submit" className="botao botao-principal" disabled={enviando}>
          {enviando ? 'Trocando…' : 'Trocar'}
        </button>
      </div>
    </form>
  )
}

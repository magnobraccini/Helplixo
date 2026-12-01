import { useEffect, useState, type FormEvent } from 'react'
import { CARGOS, criarConta, editarConta, type ComSenha, type LinhaConta } from '../api/admin'
import { ErroDaApi } from '../api/cliente'

type Props = {
  /** null = login novo. */
  conta: LinhaConta | null
  /** O administrador editando o próprio login: não dá para tirar a própria permissão. */
  euMesmo: boolean
  aoFechar: () => void
  aoCriar: (r: ComSenha) => void
  aoSalvar: (l: LinhaConta) => void
}

/** Criar ou editar um login. Quem confere as regras é o servidor; a tela mostra os erros dele em lista. */
export function FormConta({ conta, euMesmo, aoFechar, aoCriar, aoSalvar }: Props) {
  const [login, setLogin] = useState(conta?.login ?? '')
  const [nome, setNome] = useState(conta?.nome ?? '')
  const [cargo, setCargo] = useState(conta?.cargo ?? '')
  const [email, setEmail] = useState(conta?.email ?? '')
  const [administrador, setAdministrador] = useState(conta?.administrador ?? false)
  const [erros, setErros] = useState<string[]>([])
  const [enviando, setEnviando] = useState(false)

  useEffect(() => {
    const aoTeclar = (e: KeyboardEvent) => e.key === 'Escape' && aoFechar()
    document.addEventListener('keydown', aoTeclar)
    return () => document.removeEventListener('keydown', aoTeclar)
  }, [aoFechar])

  const enviar = async (e: FormEvent) => {
    e.preventDefault()
    setEnviando(true)
    setErros([])
    const pedido = { login: login.trim().toLowerCase(), nome, cargo, email, administrador }
    try {
      if (conta) aoSalvar(await editarConta(conta.login, pedido))
      else aoCriar(await criarConta(pedido))
    } catch (f) {
      setErros(f instanceof ErroDaApi ? f.erros : ['Não foi possível falar com o servidor. Confira se ele está no ar e tente de novo.'])
    } finally {
      setEnviando(false)
    }
  }

  return (
    <div className="fundo-dialogo">
      <form role="dialog" aria-modal="true" aria-labelledby="form-conta-titulo" className="dialogo admin-dialogo" onSubmit={enviar}>
        <h2 id="form-conta-titulo" className="dialogo-titulo">
          {conta ? `Editar ${conta.nome}` : 'Novo login'}
        </h2>
        <label className="campo">
          Login
          <input
            type="text"
            autoFocus={!conta}
            disabled={!!conta}
            autoComplete="off"
            value={login}
            onChange={(e) => setLogin(e.target.value)}
            placeholder="ex.: joana.silva"
          />
          {!conta && <span className="admin-ajuda">Letras minúsculas, números, ponto, hífen ou _. Não muda depois.</span>}
        </label>
        <label className="campo">
          Nome
          <input type="text" autoFocus={!!conta} value={nome} onChange={(e) => setNome(e.target.value)} />
        </label>
        <label className="campo">
          Cargo
          <select value={cargo} onChange={(e) => setCargo(e.target.value)}>
            <option value="">Escolha…</option>
            {CARGOS.map((c) => (
              <option key={c}>{c}</option>
            ))}
          </select>
        </label>
        <label className="campo">
          E-mail (para os avisos do Helplixo)
          <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="nome@prefeitura.gov.br" />
        </label>
        <label className="admin-marcar">
          <input type="checkbox" checked={administrador} disabled={euMesmo} onChange={(e) => setAdministrador(e.target.checked)} />
          Administrador (pode entrar no Helplixo Admin)
        </label>
        {euMesmo && <span className="admin-ajuda">Você não pode tirar a sua própria permissão de administrador.</span>}
        {!conta && <span className="admin-ajuda">Ao criar, aparece uma senha temporária para passar à pessoa.</span>}
        {erros.length > 0 && (
          <ul role="alert" className="lista-erros">
            {erros.map((x) => (
              <li key={x}>{x}</li>
            ))}
          </ul>
        )}
        <div className="botoes">
          <button type="button" className="botao" onClick={aoFechar}>
            Cancelar
          </button>
          <button type="submit" className="botao botao-principal" disabled={enviando}>
            {enviando ? 'Salvando…' : conta ? 'Salvar' : 'Criar login'}
          </button>
        </div>
      </form>
    </div>
  )
}

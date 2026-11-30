import { useEffect, useState, type FormEvent, type ReactNode } from 'react'
import { ErroDaApi, usarSessao } from '../api/cliente'
import { entrar, quemSou, sair, type Sessao, type Usuario } from '../api/sessao'
import './login.css'

// Login com usuário e senha do próprio app. A chave da sessão fica só até fechar o navegador (sessionStorage);
// a senha nunca é guardada. Sem sessão válida, aparece a tela de entrada.

const GUARDADA = 'helplixo-sessao'

function lerGuardada(): Sessao | null {
  try {
    const s = JSON.parse(window.sessionStorage.getItem(GUARDADA) ?? 'null') as Sessao | null
    return s && new Date(s.validaAte).getTime() > Date.now() ? s : null
  } catch {
    return null
  }
}

type Props = { children: (usuario: Usuario, aoSair: () => void) => ReactNode }

export function Portaria({ children }: Props) {
  const [sessao, setSessao] = useState<Sessao | null>(lerGuardada)
  const [conferida, setConferida] = useState(false)
  const [aviso, setAviso] = useState('')

  const perder = (mensagem: string) => {
    window.sessionStorage.removeItem(GUARDADA)
    usarSessao(null)
    setSessao(null)
    setAviso(mensagem)
  }

  // A chave vai em todo pedido; se o servidor disser 401, volta para a entrada.
  if (sessao) usarSessao(sessao.chave, () => perder('Sua sessão terminou. Entre de novo.'))

  // Ao abrir com uma sessão guardada, confere uma vez se ela ainda vale no servidor (ele pode ter reiniciado).
  const chave = sessao?.chave
  useEffect(() => {
    if (!chave) return
    let ativo = true
    quemSou()
      .then(() => ativo && setConferida(true))
      .catch(() => ativo && setConferida(true))
    return () => {
      ativo = false
    }
  }, [chave])

  if (!sessao) {
    return (
      <TelaEntrada
        aviso={aviso}
        aoEntrar={(s) => {
          window.sessionStorage.setItem(GUARDADA, JSON.stringify(s))
          setAviso('')
          setConferida(true)
          setSessao(s)
        }}
      />
    )
  }
  if (!conferida) return <div className="entrada-fundo" aria-busy="true" />
  return children(sessao.usuario, () => {
    void sair().finally(() => perder('Você saiu. Até logo!'))
  })
}

function TelaEntrada({ aviso, aoEntrar }: { aviso: string; aoEntrar: (s: Sessao) => void }) {
  const [usuario, setUsuario] = useState('')
  const [senha, setSenha] = useState('')
  const [erro, setErro] = useState('')
  const [enviando, setEnviando] = useState(false)

  const enviar = async (e: FormEvent) => {
    e.preventDefault()
    if (!usuario.trim() || !senha) {
      setErro('Digite o usuário e a senha.')
      return
    }
    setEnviando(true)
    try {
      aoEntrar(await entrar(usuario, senha))
    } catch (falha) {
      setSenha('')
      setErro(falha instanceof ErroDaApi ? falha.erros.join(' ') : 'Não foi possível falar com o servidor. Confira se ele está no ar.')
    } finally {
      setEnviando(false)
    }
  }

  return (
    <div className="entrada-fundo">
      <form className="entrada" onSubmit={enviar} aria-label="Entrar no Helplixo">
        <h1 className="entrada-titulo">Helplixo</h1>
        <p className="entrada-texto">Suporte da TI. Entre com seu usuário e senha.</p>
        {aviso && (
          <p role="status" className="entrada-aviso">
            {aviso}
          </p>
        )}
        <label className="campo">
          Usuário
          <input type="text" autoFocus autoComplete="username" value={usuario} onChange={(e) => setUsuario(e.target.value)} />
        </label>
        <label className="campo">
          Senha
          <input type="password" autoComplete="current-password" value={senha} onChange={(e) => setSenha(e.target.value)} />
        </label>
        {erro && (
          <span role="alert" className="erro">
            {erro}
          </span>
        )}
        <button type="submit" className="botao botao-principal" disabled={enviando}>
          {enviando ? 'Entrando…' : 'Entrar'}
        </button>
      </form>
    </div>
  )
}

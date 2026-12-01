import { useEffect, useState, type FormEvent, type ReactNode } from 'react'
import { ErroDaApi, usarSessao } from '../api/cliente'
import { entrar, quemSou, sair, type Sessao, type Usuario } from '../api/sessao'
import { TrocarSenha } from '../configuracoes/TrocarSenha'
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

type Props = {
  children: (usuario: Usuario, aoSair: () => void) => ReactNode
  /** O nome no cartão de entrada ("Helplixo" ou "Helplixo Admin"). */
  titulo?: string
}

export function Portaria({ children, titulo = 'Helplixo' }: Props) {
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
        titulo={titulo}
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
  const aoSair = () => {
    void sair().finally(() => perder('Você saiu. Até logo!'))
  }
  // Senha temporária (dada pelo administrador): o servidor só aceita a troca de senha; a tela também só mostra isso.
  if (sessao.usuario.trocarSenha) {
    return (
      <div className="entrada-fundo">
        <section className="entrada" aria-label="Escolha a sua senha">
          <h1 className="entrada-titulo">Escolha a sua senha</h1>
          <p className="entrada-texto">
            Olá, {sessao.usuario.nome}. Você entrou com uma senha temporária. Escolha a sua para continuar (pelo menos 8 letras).
          </p>
          <TrocarSenha
            obrigatoria
            aoTrocar={() => {
              const nova = { ...sessao, usuario: { ...sessao.usuario, trocarSenha: false } }
              window.sessionStorage.setItem(GUARDADA, JSON.stringify(nova))
              setSessao(nova)
            }}
          />
          <button type="button" className="botao" onClick={aoSair}>
            Sair
          </button>
        </section>
      </div>
    )
  }
  return children(sessao.usuario, aoSair)
}

function TelaEntrada({ titulo, aviso, aoEntrar }: { titulo: string; aviso: string; aoEntrar: (s: Sessao) => void }) {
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
      <form className="entrada" onSubmit={enviar} aria-label={`Entrar no ${titulo}`}>
        <h1 className="entrada-titulo">{titulo}</h1>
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

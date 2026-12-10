import { useCallback, useEffect, useMemo, useState } from 'react'
import { desativarConta, listarContas, reativarConta, redefinirSenha, type ComSenha, type LinhaConta } from '../api/admin'
import { ErroDaApi } from '../api/cliente'
import type { Usuario } from '../api/sessao'
import { FormConta } from './FormConta'
import { Cadastros } from './Cadastros'
import { TrilhaAuditoria } from './TrilhaAuditoria'
import './admin.css'

type Props = { usuario: Usuario; aoSair: () => void }

const mensagemDe = (falha: unknown) =>
  falha instanceof ErroDaApi ? falha.erros.join(' ') : 'Não foi possível falar com o servidor. Confira se ele está no ar e tente de novo.'

/**
 * Helplixo Admin: logins do Helplixo (criar, editar, redefinir senha, desativar e reativar).
 * Quem não é administrador vê só o aviso; mesmo assim, quem barra de verdade é o servidor (403 em /api/admin).
 */
export function TelaAdmin({ usuario, aoSair }: Props) {
  if (!usuario.administrador) {
    return (
      <div className="entrada-fundo">
        <section className="entrada" aria-label="Sem acesso">
          <h1 className="entrada-titulo">Helplixo Admin</h1>
          <p role="alert" className="entrada-aviso">
            Este login não tem acesso ao Helplixo Admin. Peça a permissão a um administrador.
          </p>
          <button type="button" className="botao botao-principal" onClick={aoSair}>
            Sair
          </button>
        </section>
      </div>
    )
  }
  return <Administracao usuario={usuario} aoSair={aoSair} />
}

function Administracao({ usuario, aoSair }: Props) {
  const [contas, setContas] = useState<LinhaConta[] | null>(null)
  const [erro, setErro] = useState('')
  const [aviso, setAviso] = useState('')
  const [busca, setBusca] = useState('')
  const [verDesativados, setVerDesativados] = useState(false)
  const [formulario, setFormulario] = useState<LinhaConta | 'novo' | null>(null)
  const [senha, setSenha] = useState<ComSenha | null>(null)
  const [confirmando, setConfirmando] = useState<string | null>(null)
  const [aba, setAba] = useState<'logins' | 'cadastros' | 'trilha'>('logins')

  const carregar = useCallback(() => {
    listarContas()
      .then((l) => {
        setContas(l)
        setErro('')
      })
      .catch((f) => setErro(mensagemDe(f)))
  }, [])
  useEffect(carregar, [carregar])

  const visiveis = useMemo(() => {
    const q = busca.trim().toLowerCase()
    return (contas ?? [])
      .filter((c) => verDesativados || c.ativo)
      .filter((c) => !q || [c.nome, c.login, c.cargo, c.email ?? ''].some((x) => x.toLowerCase().includes(q)))
  }, [contas, busca, verDesativados])

  const agir = async (acao: () => Promise<unknown>, mensagem: string) => {
    setErro('')
    try {
      await acao()
      setAviso(mensagem)
      carregar()
    } catch (f) {
      setErro(mensagemDe(f))
    }
  }

  const desativados = (contas ?? []).filter((c) => !c.ativo).length

  return (
    <div className="admin">
      <header className="admin-topo">
        <div>
          <h1 className="admin-titulo">Helplixo Admin</h1>
          <p className="admin-subtitulo">
            {aba === 'logins'
              ? 'Logins de quem usa o Helplixo. Desativar não apaga: o histórico dos chamados continua.'
              : aba === 'cadastros'
                ? 'Setores, problemas, áreas e ocorrências que aparecem nas telas do Helplixo.'
                : 'Quem fez o quê e quando: Admin, entradas, modo edição, contatos, calendário, processos, anexos e cadastros.'}
          </p>
        </div>
        <div className="admin-quem">
          <span className="selo-perfil">{usuario.nome} · administrador</span>
          <button type="button" className="botao" onClick={aoSair}>
            Sair
          </button>
        </div>
      </header>

      <div role="tablist" aria-label="Helplixo Admin" className="abas-linha admin-abas">
        <button type="button" role="tab" aria-selected={aba === 'logins'} onClick={() => setAba('logins')}>
          Logins
        </button>
        <button type="button" role="tab" aria-selected={aba === 'cadastros'} onClick={() => setAba('cadastros')}>
          Cadastros
        </button>
        <button type="button" role="tab" aria-selected={aba === 'trilha'} onClick={() => setAba('trilha')}>
          Trilha de auditoria
        </button>
      </div>

      {aba === 'cadastros' && <Cadastros />}
      {aba === 'trilha' && <TrilhaAuditoria />}
      {aba === 'logins' && (
        <>
          <div className="admin-barra">
            <input
              type="search"
              className="admin-busca"
              aria-label="Procurar login"
              placeholder="Procurar por nome, login, cargo ou e-mail"
              value={busca}
              onChange={(e) => setBusca(e.target.value)}
            />
            <label className="admin-marcar">
              <input type="checkbox" checked={verDesativados} onChange={(e) => setVerDesativados(e.target.checked)} />
              Mostrar desativados ({desativados})
            </label>
            <button type="button" className="botao botao-principal" onClick={() => setFormulario('novo')}>
              Novo login
            </button>
          </div>

          {aviso && (
            <p role="status" className="admin-aviso">
              {aviso}
            </p>
          )}
          {erro && (
            <p role="alert" className="erro">
              {erro}
            </p>
          )}

          {contas === null && !erro && <p className="lista-vazia">Carregando…</p>}
          {contas !== null && (
            <div className="tabela-rolagem">
              <table className="tabela-simples admin-tabela">
                <thead>
                  <tr>
                    <th>Nome</th>
                    <th>Login</th>
                    <th>Cargo</th>
                    <th>E-mail</th>
                    <th>Situação</th>
                    <th aria-label="Ações" />
                  </tr>
                </thead>
                <tbody>
                  {visiveis.map((c) => (
                    <tr key={c.login} className={c.ativo ? undefined : 'admin-desativado'}>
                      <td>
                        {c.nome}
                        {c.login === usuario.login && <span className="admin-voce"> (você)</span>}
                      </td>
                      <td className="admin-login">{c.login}</td>
                      <td>{c.cargo}</td>
                      <td>{c.email ?? '—'}</td>
                      <td>
                        <span className={`pilula-status ${c.ativo ? 'admin-ativo' : 'etiqueta-cinza'}`}>{c.ativo ? 'Ativo' : 'Desativado'}</span>
                        {c.administrador && <span className="pilula-status admin-selo">Administrador</span>}
                        {c.ativo && c.senhaTemporaria && <span className="admin-dica">ainda não escolheu a senha</span>}
                      </td>
                      <td className="admin-acoes">
                        {confirmando === c.login ? (
                          <>
                            <span className="admin-pergunta">Desativar {c.login}?</span>
                            <button
                              type="button"
                              className="botao-pequeno botao-perigo-cheio"
                              onClick={() => {
                                setConfirmando(null)
                                void agir(() => desativarConta(c.login), `${c.nome} foi desativado(a). As sessões dele(a) foram encerradas.`)
                              }}
                            >
                              Sim, desativar
                            </button>
                            <button type="button" className="botao-pequeno" onClick={() => setConfirmando(null)}>
                              Não
                            </button>
                          </>
                        ) : (
                          <>
                            <button type="button" className="botao-pequeno" onClick={() => setFormulario(c)}>
                              Editar
                            </button>
                            {c.ativo ? (
                              <>
                                <button
                                  type="button"
                                  className="botao-pequeno"
                                  onClick={() =>
                                    void agir(async () => setSenha(await redefinirSenha(c.login)), `A senha de ${c.nome} foi redefinida.`)
                                  }
                                >
                                  Redefinir senha
                                </button>
                                {c.login !== usuario.login && (
                                  <button type="button" className="botao-pequeno botao-perigo" onClick={() => setConfirmando(c.login)}>
                                    Desativar
                                  </button>
                                )}
                              </>
                            ) : (
                              <button
                                type="button"
                                className="botao-pequeno"
                                onClick={() => void agir(() => reativarConta(c.login), `${c.nome} foi reativado(a).`)}
                              >
                                Reativar
                              </button>
                            )}
                          </>
                        )}
                      </td>
                    </tr>
                  ))}
                  {visiveis.length === 0 && (
                    <tr>
                      <td colSpan={6} className="lista-vazia">
                        Nenhum login encontrado.
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
          )}
        </>
      )}

      {formulario && (
        <FormConta
          conta={formulario === 'novo' ? null : formulario}
          euMesmo={formulario !== 'novo' && formulario.login === usuario.login}
          aoFechar={() => setFormulario(null)}
          aoCriar={(r) => {
            setFormulario(null)
            setSenha(r)
            setAviso(`Login ${r.conta.login} criado.`)
            carregar()
          }}
          aoSalvar={(l) => {
            setFormulario(null)
            setAviso(`${l.nome} foi atualizado(a).`)
            carregar()
          }}
        />
      )}
      {senha && <CaixaSenha dados={senha} aoFechar={() => setSenha(null)} />}
    </div>
  )
}

/** Mostra a senha temporária UMA vez. Ao fechar, a tela esquece (não fica em lugar nenhum). */
function CaixaSenha({ dados, aoFechar }: { dados: ComSenha; aoFechar: () => void }) {
  const [copiada, setCopiada] = useState(false)
  useEffect(() => {
    const aoTeclar = (e: KeyboardEvent) => e.key === 'Escape' && aoFechar()
    document.addEventListener('keydown', aoTeclar)
    return () => document.removeEventListener('keydown', aoTeclar)
  }, [aoFechar])
  return (
    <div className="fundo-dialogo">
      <div role="dialog" aria-modal="true" aria-labelledby="senha-temp-titulo" className="dialogo admin-dialogo">
        <h2 id="senha-temp-titulo" className="dialogo-titulo">
          Senha temporária de {dados.conta.nome}
        </h2>
        <p className="dialogo-texto">
          Passe esta senha para {dados.conta.nome} (login <strong>{dados.conta.login}</strong>). No primeiro acesso, a pessoa escolhe a dela.
        </p>
        <output className="admin-senha" aria-label="Senha temporária">
          {dados.senhaTemporaria}
        </output>
        <p className="admin-alerta">Anote agora: esta senha não aparece de novo. Nunca a envie por e-mail.</p>
        <div className="botoes">
          <button
            type="button"
            className="botao"
            onClick={() => {
              void navigator.clipboard?.writeText(dados.senhaTemporaria).then(() => setCopiada(true))
            }}
          >
            {copiada ? 'Copiada' : 'Copiar'}
          </button>
          <button type="button" className="botao botao-principal" onClick={aoFechar}>
            Já anotei
          </button>
        </div>
      </div>
    </div>
  )
}

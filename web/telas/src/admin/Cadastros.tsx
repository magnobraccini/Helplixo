import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { adicionarCadastro, desativarCadastro, listarCadastrosAdmin, reativarCadastro, type ListaAdmin } from '../api/cadastros'
import { ErroDaApi } from '../api/cliente'

const mensagemDe = (falha: unknown) =>
  falha instanceof ErroDaApi ? falha.erros.join(' ') : 'Não foi possível falar com o servidor. Confira se ele está no ar e tente de novo.'

const DICAS: Record<string, string> = {
  setor: 'Formato Setor - Secretaria (ex.: Protocolo - SEAD). Também viram os locais da máquina, junto com o Depósito da TI e a Assistência técnica.',
  problema: 'O que o usuário relata ao abrir o chamado.',
  area: 'Quem na TI cuida do chamado.',
  ocorrencia: 'O tipo do pedido (solicitação, defeito...).',
}

/**
 * Cadastros (PROJECAO.md, fase 1, item 3): as listas que aparecem nas telas. Adicionar, desativar e reativar;
 * não existe apagar nem renomear (para corrigir um nome, crie o certo e desative o errado).
 */
export function Cadastros() {
  const [listas, setListas] = useState<ListaAdmin[] | null>(null)
  const [escolhida, setEscolhida] = useState('setor')
  const [novo, setNovo] = useState('')
  const [verDesativados, setVerDesativados] = useState(false)
  const [erro, setErro] = useState('')
  const [aviso, setAviso] = useState('')
  const [enviando, setEnviando] = useState(false)

  const carregar = useCallback(() => {
    listarCadastrosAdmin()
      .then((l) => {
        setListas(l)
        setErro('')
      })
      .catch((f) => setErro(mensagemDe(f)))
  }, [])
  useEffect(carregar, [carregar])

  const lista = listas?.find((l) => l.lista === escolhida)
  const desativados = lista?.itens.filter((i) => !i.ativo).length ?? 0
  const visiveis = (lista?.itens ?? []).filter((i) => verDesativados || i.ativo)

  const agir = async (acao: () => Promise<unknown>, mensagem: string) => {
    setErro('')
    setAviso('')
    setEnviando(true)
    try {
      await acao()
      setAviso(mensagem)
      carregar()
      return true
    } catch (f) {
      setErro(mensagemDe(f))
      return false
    } finally {
      setEnviando(false)
    }
  }

  const adicionar = async (e: FormEvent) => {
    e.preventDefault()
    const nome = novo.trim()
    if (await agir(() => adicionarCadastro(escolhida, nome), `${nome} entrou em ${lista?.nome ?? 'a lista'}.`)) setNovo('')
  }

  return (
    <>
      <div role="tablist" aria-label="Listas" className="admin-listas">
        {(listas ?? []).map((l) => (
          <button
            key={l.lista}
            type="button"
            role="tab"
            aria-selected={l.lista === escolhida}
            className="admin-lista"
            onClick={() => {
              setEscolhida(l.lista)
              setNovo('')
              setErro('')
              setAviso('')
            }}
          >
            {l.nome} <span className="admin-conta">{l.itens.filter((i) => i.ativo).length}</span>
          </button>
        ))}
      </div>

      {lista && (
        <>
          <p className="admin-ajuda">{DICAS[lista.lista]} Desativar tira das sugestões, mas o que já foi gravado continua com o nome.</p>
          <form className="admin-barra" onSubmit={(e) => void adicionar(e)}>
            <input
              className="admin-busca"
              aria-label={`Novo item em ${lista.nome}`}
              placeholder={lista.lista === 'setor' ? 'Ex.: Almoxarifado - SEAD' : 'Nome do item novo'}
              maxLength={200}
              value={novo}
              onChange={(e) => setNovo(e.target.value)}
            />
            <button type="submit" className="botao botao-principal" disabled={enviando || !novo.trim()}>
              Adicionar
            </button>
            <label className="admin-marcar">
              <input type="checkbox" checked={verDesativados} onChange={(e) => setVerDesativados(e.target.checked)} />
              Mostrar desativados ({desativados})
            </label>
          </form>
        </>
      )}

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
      {listas === null && !erro && <p className="lista-vazia">Carregando…</p>}

      {lista && (
        <div className="tabela-rolagem">
          <table className="tabela-simples admin-tabela admin-tabela-cadastro">
            <thead>
              <tr>
                <th>Nome</th>
                <th>Situação</th>
                <th aria-label="Ações" />
              </tr>
            </thead>
            <tbody>
              {visiveis.map((i) => (
                <tr key={i.nome} className={i.ativo ? undefined : 'admin-desativado'}>
                  <td>{i.nome}</td>
                  <td>
                    <span className={`pilula-status ${i.ativo ? 'admin-ativo' : 'etiqueta-cinza'}`}>{i.ativo ? 'Ativo' : 'Desativado'}</span>
                  </td>
                  <td className="admin-acoes">
                    {i.ativo ? (
                      <button
                        type="button"
                        className="botao-pequeno botao-perigo"
                        disabled={enviando}
                        aria-label={`Desativar ${i.nome}`}
                        onClick={() => void agir(() => desativarCadastro(i.lista, i.nome), `${i.nome} foi desativado. Volta com Reativar.`)}
                      >
                        Desativar
                      </button>
                    ) : (
                      <button
                        type="button"
                        className="botao-pequeno"
                        disabled={enviando}
                        aria-label={`Reativar ${i.nome}`}
                        onClick={() => void agir(() => reativarCadastro(i.lista, i.nome), `${i.nome} foi reativado.`)}
                      >
                        Reativar
                      </button>
                    )}
                  </td>
                </tr>
              ))}
              {visiveis.length === 0 && (
                <tr>
                  <td colSpan={3} className="lista-vazia">
                    Nenhum item.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      )}
    </>
  )
}

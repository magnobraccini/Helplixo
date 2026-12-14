import { useCallback, useEffect, useState } from 'react'
import { listarAvisosDePrazo, type AvisoPrazo, type Chamado, type StatusChamado } from './api/chamados'
import { buscarSaude } from './api/saude'
import { FILTRO_INICIAL, type Filtro } from './chamados/estado'
import type { AbaChamado } from './chamados/FichaChamado'
import { TelaChamados } from './chamados/TelaChamados'
import { TelaInicio } from './inicio/TelaInicio'
import type { Maquina } from './api/inventario'
import type { AbaMaquina } from './inventario/FichaMaquina'
import { TelaInventario } from './inventario/TelaInventario'
import { TelaEstoque } from './estoque/TelaEstoque'
import { avisosEstoque, type Aviso as AvisoEstoque } from './api/estoque'
import type { DetalheProcesso } from './api/processos'
import { TelaProcessos } from './processos/TelaProcessos'
import type { Rascunho } from './processos/EditorProcesso'
import { rascunhoDoChamado } from './processos/rascunho'
import { TelaContatos, type Visao as VisaoContatos } from './contatos/TelaContatos'
import { BuscaGlobal } from './busca/BuscaGlobal'
import type { Destino } from './busca/grupos'
import { listarLembretes, type Lembrete } from './api/calendario'
import { faltaTexto } from './calendario/regras'
import { TelaCalendario } from './calendario/TelaCalendario'
import { TelaFerramentas } from './ferramentas/TelaFerramentas'
import type { Notificacao } from './leiaute/Topo'
import { Configuracoes } from './configuracoes/Configuracoes'
import { SenhaEdicao } from './configuracoes/SenhaEdicao'
import { useEdicao } from './edicao/useEdicao'
import { Capa } from './leiaute/Capa'
import { Lateral } from './leiaute/Lateral'
import { Topo } from './leiaute/Topo'
import { useAvisoRapido } from './leiaute/useAvisoRapido'
import './leiaute/leiaute.css'
import { definicaoDe, PERFIL_PROVISORIO, PESSOA_DO_PERFIL, TECNICOS_PROVISORIOS, type Secao } from './secoes'
import { listarTecnicos, type Usuario } from './api/sessao'
import { useTema } from './tema/useTema'
import { lerRecentes, registrarRecente, type Recente } from './util/recentes'
import { useAgora } from './util/useAgora'

type Dialogo = 'nenhum' | 'configuracoes' | 'senha' | 'busca'

/** O chamado (ou a máquina) aberto e a aba ficam aqui para sobreviver à troca de seção. */
type EstadoChamados = { aberto: string | null; aba: AbaChamado }
type EstadoInventario = { aberta: string | null; aba: AbaMaquina }

type Props = {
  /** Quem entrou (login). Sem login (nos testes de tela), vale o perfil provisório: Triagem, Lúcia. */
  usuario?: Usuario
  aoSair?: () => void
}

function App({ usuario, aoSair }: Props = {}) {
  const [secao, setSecao] = useState<Secao>('inicio')
  const [dialogo, setDialogo] = useState<Dialogo>('nenhum')
  const [servidorFora, setServidorFora] = useState(false)
  const [chamados, setChamados] = useState<EstadoChamados>({ aberto: null, aba: 'dados' })
  const [filtroChamados, setFiltroChamados] = useState<Filtro>(FILTRO_INICIAL)
  const [inventario, setInventario] = useState<EstadoInventario>({ aberta: null, aba: 'ident' })
  const [processoAberto, setProcessoAberto] = useState<string | null>(null)
  const [rascunho, setRascunho] = useState<Rascunho | null>(null)
  const [recentes, setRecentes] = useState<Recente[]>(lerRecentes)
  // A busca única pode abrir os Contatos já filtrados; a contagem troca a `key` e recomeça a tela.
  const [contatosInicio, setContatosInicio] = useState<{ visao: VisaoContatos; q: string; vez: number }>({ visao: 'internos', q: '', vez: 0 })
  const tema = useTema()
  const edicao = useEdicao()
  const { mensagem, avisar } = useAvisoRapido()
  const agora = useAgora()
  const def = definicaoDe(secao)
  const [lembretes, setLembretes] = useState<Lembrete[]>([])
  const [recargaLembretes, setRecargaLembretes] = useState(0)
  const perfil = usuario?.cargo ?? PERFIL_PROVISORIO
  const eu = usuario?.nome ?? PESSOA_DO_PERFIL[perfil] ?? perfil
  // Os técnicos vêm do cadastro de usuários do servidor; até chegarem, a lista provisória.
  const [tecnicos, setTecnicos] = useState<string[]>(TECNICOS_PROVISORIOS)
  useEffect(() => {
    if (!usuario) return
    let ativo = true
    listarTecnicos()
      .then((l) => ativo && l.length > 0 && setTecnicos(l))
      .catch(() => {})
    return () => {
      ativo = false
    }
  }, [usuario])
  const quem = { usuario: eu, cargo: perfil }

  // Lembretes do calendário: aparecem só no sino. Confere a cada minuto e depois de cada mudança.
  useEffect(() => {
    let ativo = true
    listarLembretes()
      .then((l) => ativo && setLembretes(l))
      .catch(() => {})
    return () => {
      ativo = false
    }
  }, [agora, recargaLembretes])
  // Prazo dos chamados: o técnico vê os dele; o Chefe de TI, todos. Também confere a cada minuto.
  const [avisosPrazo, setAvisosPrazo] = useState<AvisoPrazo[]>([])
  const avisaPrazo = !!usuario && (perfil === 'Técnico' || perfil === 'Chefe de TI')
  useEffect(() => {
    if (!avisaPrazo) return
    let ativo = true
    listarAvisosDePrazo({ usuario: eu, cargo: perfil })
      .then((l) => ativo && setAvisosPrazo(l))
      .catch(() => {})
    return () => {
      ativo = false
    }
  }, [agora, avisaPrazo, eu, perfil])
  // Estoque abaixo do mínimo: card no Início para todos; no sino, para quem movimenta (Técnico e Chefe de TI).
  const [baixoEstoque, setBaixoEstoque] = useState<AvisoEstoque[]>([])
  useEffect(() => {
    let ativo = true
    avisosEstoque(perfil)
      .then((l) => ativo && setBaixoEstoque(Array.isArray(l) ? l : []))
      .catch(() => {})
    return () => {
      ativo = false
    }
  }, [agora, perfil])
  const [estoqueAbrir, setEstoqueAbrir] = useState<{ codigo: string | null; vez: number }>({ codigo: null, vez: 0 })
  const abrirItemEstoque = (codigo: string | null) => {
    setEstoqueAbrir((e) => ({ codigo, vez: e.vez + 1 }))
    setSecao('estoque')
  }
  const notificacoes: Notificacao[] = [
    ...(avisaPrazo ? avisosPrazo : []).map((a) => ({
      id: `prazo-${a.numero}-${a.situacao}`,
      texto: a.texto,
      quando: a.situacao === 'atrasado' ? 'prazo vencido' : 'vence logo',
      chamado: a.numero,
    })),
    ...lembretes.map((l) => ({ id: `${l.id}-${l.inicio}`, texto: l.texto, quando: faltaTexto(l.faltaMinutos) })),
    ...(avisaPrazo ? baixoEstoque : []).map((a) => ({
      id: `estoque-${a.codigo}-${a.deposito}-${a.quantidade}`,
      texto: `Estoque baixo: ${a.nome} (${a.quantidade} de mínimo ${a.minimo} ${a.unidade})`,
      quando: a.deposito,
      item: a.codigo,
    })),
  ]

  // Confere uma vez se o servidor está no ar; se não estiver, a página avisa.
  useEffect(() => {
    let ativo = true
    buscarSaude()
      .then(() => ativo && setServidorFora(false))
      .catch(() => ativo && setServidorFora(true))
    return () => {
      ativo = false
    }
  }, [])

  const fecharDialogo = useCallback(() => setDialogo('nenhum'), [])

  // Ctrl K (ou Cmd K no Mac) abre a busca única de qualquer lugar.
  useEffect(() => {
    const aoTeclar = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault()
        setDialogo('busca')
      }
    }
    document.addEventListener('keydown', aoTeclar)
    return () => document.removeEventListener('keydown', aoTeclar)
  }, [])

  const alternarEdicao = () => {
    if (edicao.ligado) {
      void edicao.sair()
      avisar('Modo edição desligado.')
    } else {
      setDialogo('senha')
    }
  }

  const abrirMaquina = (nSemin: string) => {
    setInventario({ aberta: nSemin, aba: 'ident' })
    setSecao('inventario')
  }

  const abrirChamado = (numero: string) => {
    setChamados({ aberto: numero, aba: 'dados' })
    setSecao('chamados')
  }

  // Os cards do Início abrem a lista já filtrada (como na maquete: limpa técnico, secretaria e busca).
  const abrirListaChamados = (status: StatusChamado) => {
    setFiltroChamados((f) => ({ ...f, status, tecnico: '', secretaria: '', busca: '', ...(status === 'Fechado' ? { periodo: '30' as const } : {}) }))
    setChamados({ aberto: null, aba: 'dados' })
    setSecao('chamados')
  }

  const visitarChamado = useCallback((c: Chamado) => {
    setRecentes(
      registrarRecente({
        tipo: 'chamado',
        id: c.numero,
        titulo: `Chamado ${c.numero} · ${c.problema}`,
        local: `Chamados · ${c.setor}`,
        quando: Date.now(),
      }),
    )
  }, [])

  const visitarMaquina = useCallback((m: Maquina) => {
    setRecentes(
      registrarRecente({
        tipo: 'maquina',
        id: m.nSemin,
        titulo: `${m.nSemin} · ${m.tipo} ${m.modelo}`,
        local: `Inventário · ${m.local}`,
        quando: Date.now(),
      }),
    )
  }, [])

  const visitarProcesso = useCallback((d: DetalheProcesso) => {
    setRecentes(
      registrarRecente({
        tipo: 'processo',
        id: d.processo.id,
        titulo: d.processo.titulo,
        local: d.caminho.join(' › ') || 'Processos',
        quando: Date.now(),
      }),
    )
  }, [])

  const abrirProcesso = (id: string) => {
    setProcessoAberto(id)
    setSecao('processos')
  }

  const abrirDaBusca = (d: Destino) => {
    if (d.tipo === 'chamado') abrirChamado(d.id)
    else if (d.tipo === 'maquina') abrirMaquina(d.id)
    else if (d.tipo === 'processo') abrirProcesso(d.id)
    else if (d.tipo === 'estoque') abrirItemEstoque(d.id)
    else {
      setContatosInicio((c) => ({ visao: d.visao, q: d.q, vez: c.vez + 1 }))
      setSecao('contatos')
    }
  }

  const abrirRecente = (r: Recente) => (r.tipo === 'maquina' ? abrirMaquina(r.id) : r.tipo === 'processo' ? abrirProcesso(r.id) : abrirChamado(r.id))

  const caminho =
    secao === 'chamados' && chamados.aberto
      ? ['Chamados', chamados.aberto]
      : secao === 'inventario' && inventario.aberta
        ? ['Inventário', inventario.aberta]
        : [def.titulo]

  return (
    <div className="app">
      <Lateral
        secaoAtual={secao}
        aoEscolher={setSecao}
        aoAbrirConfiguracoes={() => setDialogo('configuracoes')}
        aoAbrirBusca={() => setDialogo('busca')}
      />

      <div className="conteudo">
        <Topo
          caminho={caminho}
          perfil={perfil}
          editando={edicao.ligado}
          notificacoes={notificacoes}
          aoAbrirNotificacao={(n) => (n.chamado ? abrirChamado(n.chamado) : n.item ? abrirItemEstoque(n.item) : setSecao('calendario'))}
        />
        <Capa cena={def.cena} tema={tema.efetivo} />

        <main className="pagina">
          {servidorFora && (
            <p role="alert" className="pagina-em-breve">
              Servidor fora do ar. Confira se ele está rodando na porta 8080.
            </p>
          )}

          {/* Sempre montada: filtros, chamado aberto e aba continuam iguais ao voltar. */}
          <section hidden={secao !== 'chamados'} className="secao">
            <TelaChamados
              aberto={chamados.aberto}
              aba={chamados.aba}
              aoAbrir={(numero, aba) => setChamados({ aberto: numero, aba })}
              aoVoltar={() => setChamados({ aberto: null, aba: 'dados' })}
              aoAbrirMaquina={abrirMaquina}
              aoAbrirProcesso={abrirProcesso}
              aoVirarProcesso={(c) => {
                setRascunho(rascunhoDoChamado(c))
                setSecao('processos')
              }}
              aoVisitarChamado={visitarChamado}
              filtro={filtroChamados}
              aoMudarFiltro={setFiltroChamados}
              avisar={avisar}
              tecnicos={tecnicos}
              agora={agora}
              quem={quem}
            />
          </section>

          {secao === 'inicio' && (
            <section className="secao">
              <TelaInicio
                perfil={perfil}
                eu={eu}
                agora={agora}
                recentes={recentes.slice(0, 5)}
                aoAbrirChamado={abrirChamado}
                aoAbrirLista={abrirListaChamados}
                aoIrCalendario={() => setSecao('calendario')}
                aoAbrirRecente={abrirRecente}
                baixoEstoque={baixoEstoque}
                aoAbrirEstoque={abrirItemEstoque}
              />
            </section>
          )}

          {/* Sempre montada: a busca, a máquina aberta e a aba continuam iguais ao voltar. */}
          <section hidden={secao !== 'inventario'} className="secao">
            <TelaInventario
              aberta={inventario.aberta}
              aba={inventario.aba}
              aoAbrir={(nSemin, aba) => setInventario({ aberta: nSemin, aba })}
              aoVoltar={() => setInventario({ aberta: null, aba: 'ident' })}
              aoAbrirChamado={abrirChamado}
              aoVisitar={visitarMaquina}
              vistas={recentes}
              editando={edicao.ligado}
              autoria={{ chave: edicao.chave, usuario: eu }}
              avisar={avisar}
              tecnicos={tecnicos}
              agora={agora}
            />
          </section>

          {secao === 'estoque' && (
            <section className="secao">
              <TelaEstoque
                key={estoqueAbrir.vez}
                itemInicial={estoqueAbrir.codigo}
                editando={edicao.ligado}
                quem={{ ...quem, chave: edicao.chave }}
                agora={agora}
                avisar={avisar}
                aoAbrirChamado={abrirChamado}
              />
            </section>
          )}

          {/* Sempre montada: a árvore aberta, a busca e o processo lido continuam iguais ao voltar. */}
          <section hidden={secao !== 'processos'} className="secao">
            <TelaProcessos
              aberto={processoAberto}
              aoAbrir={setProcessoAberto}
              aoFechar={() => setProcessoAberto(null)}
              aoVisitar={visitarProcesso}
              avisar={avisar}
              editando={edicao.ligado}
              chave={edicao.chave}
              usuario={eu}
              rascunho={rascunho}
              aoUsarRascunho={() => setRascunho(null)}
            />
          </section>

          {secao === 'contatos' && (
            <section className="secao">
              <TelaContatos key={contatosInicio.vez} inicio={contatosInicio} editando={edicao.ligado} chave={edicao.chave} avisar={avisar} />
            </section>
          )}

          {secao === 'calendario' && (
            <section className="secao">
              <TelaCalendario
                agora={agora}
                editando={edicao.ligado}
                quem={{ ...quem, chave: edicao.chave }}
                avisar={avisar}
                aoMudar={() => setRecargaLembretes((n) => n + 1)}
              />
            </section>
          )}

          {secao === 'ferramentas' && (
            <section className="secao">
              <TelaFerramentas avisar={avisar} />
            </section>
          )}
        </main>
      </div>

      {dialogo === 'configuracoes' && (
        <Configuracoes
          tema={tema.preferencia}
          aoEscolherTema={tema.escolher}
          editando={edicao.ligado}
          aoAlternarEdicao={alternarEdicao}
          aoFechar={fecharDialogo}
          quem={`${eu} · ${perfil}`}
          aoSair={aoSair}
        />
      )}
      {dialogo === 'busca' && <BuscaGlobal agora={agora} aoAbrir={abrirDaBusca} aoFechar={fecharDialogo} />}
      {dialogo === 'senha' && (
        <SenhaEdicao
          entrar={edicao.entrar}
          aoEntrar={() => {
            setDialogo('nenhum')
            avisar('Modo edição ligado. As alterações valem para todos.')
          }}
          aoCancelar={fecharDialogo}
        />
      )}
      {mensagem && (
        <div role="status" className="aviso-rapido">
          {mensagem}
        </div>
      )}
    </div>
  )
}

export default App

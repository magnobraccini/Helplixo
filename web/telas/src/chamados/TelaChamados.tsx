import { useEffect, useState } from 'react'
import {
  assumirChamado,
  buscarChamado,
  listarChamados,
  PODEM_ATRIBUIR,
  PODEM_REGISTRAR,
  trocarTecnico,
  type Chamado,
  type QuemRegistra,
} from '../api/chamados'
import { ErroDaApi } from '../api/cliente'
import { CabecalhoPagina } from '../leiaute/CabecalhoPagina'
import { DIA, idade, inicioDoDia, instante, isoData } from '../util/datas'
import { formularioNovo, type DadosFormulario, type Filtro } from './estado'
import { FichaChamado, type AbaChamado } from './FichaChamado'
import { ListaChamados } from './ListaChamados'
import { VisualizarPdf } from './VisualizarPdf'
import { FormRegistro } from './FormRegistro'
import { intervaloDoPeriodo } from './regras'
import './chamados.css'

type Props = {
  /** Nº do chamado aberto na ficha (null = lista). Fica no App para sobreviver à troca de seção. */
  aberto: string | null
  aba: AbaChamado
  aoAbrir: (numero: string, aba: AbaChamado) => void
  aoVoltar: () => void
  aoAbrirMaquina: (nSemin: string) => void
  aoAbrirProcesso?: (id: string) => void
  aoVirarProcesso?: (c: Chamado) => void
  /** Chamado aberto na ficha (para o "Continue de onde parou"). */
  aoVisitarChamado: (c: Chamado) => void
  /** O filtro fica no App: os cards do Início abrem a lista já filtrada. */
  filtro: Filtro
  aoMudarFiltro: (f: Filtro) => void
  avisar: (mensagem: string) => void
  tecnicos: string[]
  agora: number
  /** Quem está usando (até existir o login). Decide se pode registrar e escolher técnico. */
  quem: QuemRegistra
}

/** O que chegou do servidor e de qual pedido (chave). Enquanto a chave não bate, a lista está carregando. */
type Carga = { chave: string; doPeriodo: Chamado[]; recentes: Chamado[]; erro: string }

export function TelaChamados(p: Props) {
  const filtro = p.filtro
  const [carga, setCarga] = useState<Carga>({ chave: '', doPeriodo: [], recentes: [], erro: '' })
  const [detalhes, setDetalhes] = useState<Record<string, Chamado>>({})
  const [formularios, setFormularios] = useState<Record<string, DadosFormulario>>({})
  const [recarga, setRecarga] = useState(0)
  const [selecionados, setSelecionados] = useState<string[]>([])
  const [pdf, setPdf] = useState<Chamado[] | null>(null)
  const [registrando, setRegistrando] = useState(false)
  const podeRegistrar = PODEM_REGISTRAR.includes(p.quem.cargo)
  const podeAtribuir = PODEM_ATRIBUIR.includes(p.quem.cargo)

  // O período decide o que vem do servidor; status, secretaria, técnico e busca filtram aqui.
  // (O pedido só muda quando vira o dia, por isso o "hoje" e não o minuto.)
  const hoje = isoData(new Date(p.agora))
  const intervalo = intervaloDoPeriodo(filtro.periodo, filtro.de, filtro.ate, inicioDoDia(p.agora))
  const de = intervalo?.de
  const ate = intervalo?.ate
  const chave = de && ate ? `${de}|${ate}|${hoje}|${recarga}` : ''
  const carregando = chave !== '' && carga.chave !== chave
  const doPeriodo = carga.doPeriodo

  useEffect(() => {
    if (!de || !ate) return
    let ativo = true
    const seteDias = isoData(new Date(instante(`${hoje}T00:00:00`) - 7 * DIA))
    Promise.all([listarChamados(de, ate), listarChamados(seteDias, hoje)])
      .then(([lista, ultimos]) => ativo && setCarga({ chave, doPeriodo: lista, recentes: ultimos, erro: '' }))
      .catch(() => ativo && setCarga((c) => ({ ...c, chave, erro: 'Não foi possível carregar os chamados. Confira se o servidor está no ar.' })))
    return () => {
      ativo = false
    }
  }, [de, ate, hoje, chave])

  // Ao abrir a ficha, busca o chamado completo (pode ter vindo de um link, fora do período da lista).
  const aberto = p.aberto
  useEffect(() => {
    if (!aberto) return
    let ativo = true
    buscarChamado(aberto)
      .then((c) => {
        if (!ativo) return
        setDetalhes((d) => ({ ...d, [c.numero]: c }))
        p.aoVisitarChamado(c)
      })
      .catch(() => ativo && p.avisar(`Não foi possível abrir o chamado ${aberto}.`))
    return () => {
      ativo = false
    }
    // só quando muda o chamado aberto (as funções do App não mudam o que se busca)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [aberto])

  const chamado = aberto ? (detalhes[aberto] ?? doPeriodo.find((c) => c.numero === aberto) ?? null) : null

  const atualizado = (c: Chamado, mensagem: string) => {
    setDetalhes((d) => ({ ...d, [c.numero]: c }))
    setCarga((k) => ({ ...k, doPeriodo: k.doPeriodo.map((x) => (x.numero === c.numero ? c : x)) }))
    p.avisar(mensagem)
  }

  const salvo = (c: Chamado, mensagem: string) => {
    setDetalhes((d) => ({ ...d, [c.numero]: c }))
    setCarga((k) => ({ ...k, doPeriodo: k.doPeriodo.map((x) => (x.numero === c.numero ? c : x)) }))
    setFormularios((f) => ({ ...f, [c.numero]: formularioNovo(c, Date.now()) }))
    p.avisar(mensagem)
  }

  const gerarPdfDosSelecionados = () => {
    const lista = selecionados.map((n) => detalhes[n] ?? doPeriodo.find((c) => c.numero === n)).filter((c): c is Chamado => !!c)
    if (lista.length) setPdf(lista)
  }
  // Assumir e trocar técnico: o servidor devolve o chamado como ficou, e ele entra na lista e na ficha.
  const trocarNaTela = (c: Chamado) => {
    setDetalhes((d) => ({ ...d, [c.numero]: c }))
    setCarga((k) => ({ ...k, doPeriodo: k.doPeriodo.map((x) => (x.numero === c.numero ? c : x)) }))
  }
  const falhou = (falha: unknown) =>
    p.avisar(falha instanceof ErroDaApi ? falha.erros.join(' ') : 'Não foi possível falar com o servidor. Confira se ele está no ar.')
  const assumir = (numero: string) =>
    assumirChamado(numero, p.quem)
      .then((c) => {
        trocarNaTela(c)
        p.avisar(`Você assumiu o chamado ${c.numero}. Status: em andamento.`)
      })
      .catch(falhou)
  const mudarTecnico = (numero: string, tecnico: string) =>
    trocarTecnico(numero, tecnico, p.quem)
      .then((c) => {
        trocarNaTela(c)
        p.avisar(c.tecnico ? `Chamado ${c.numero} agora está com ${c.tecnico}.` : `Chamado ${c.numero} ficou sem técnico.`)
      })
      .catch(falhou)

  const registrado = (c: Chamado) => {
    setRegistrando(false)
    setRecarga((n) => n + 1)
    p.aoMudarFiltro({ ...filtro, status: 'Aberto' })
    p.avisar(`Chamado ${c.numero} registrado para ${c.contato} (${c.setor})${c.nSemin ? `, máquina ${c.nSemin}` : ', sem máquina'}.`)
  }

  const janelaPdf = pdf && <VisualizarPdf chamados={pdf} aoFechar={() => setPdf(null)} />

  const abrir = (numero: string, aba: AbaChamado) => {
    // O formulário do chamado é guardado: trocar de aba ou de seção não perde o que foi digitado.
    if (!formularios[numero]) {
      const c = doPeriodo.find((x) => x.numero === numero) ?? detalhes[numero]
      if (c) setFormularios((f) => ({ ...f, [numero]: formularioNovo(c, Date.now()) }))
    }
    p.aoAbrir(numero, aba)
  }

  if (aberto) {
    if (!chamado) {
      return (
        <>
          <CabecalhoPagina titulo={`Chamado ${aberto}`} subtitulo="Carregando…" />
        </>
      )
    }
    const formulario = formularios[chamado.numero] ?? formularioNovo(chamado, p.agora)
    return (
      <>
        <CabecalhoPagina
          titulo={`Chamado ${chamado.numero} · ${chamado.problema}`}
          subtitulo={`${chamado.contato} · ${chamado.setor} · ${chamado.nSemin ? `máquina ${chamado.nSemin}` : 'sem máquina'} · aberto ${idade(instante(chamado.abertoEm), p.agora)}`}
        />
        <FichaChamado
          chamado={chamado}
          aba={p.aba}
          aoTrocarAba={(aba) => abrir(chamado.numero, aba)}
          aoVoltar={() => {
            setRecarga((n) => n + 1)
            p.aoVoltar()
          }}
          aoGerarPdf={() => setPdf([chamado])}
          aoAssumir={podeAtribuir ? () => void assumir(chamado.numero) : undefined}
          podeMovimentar={podeAtribuir}
          aoAbrirProcesso={p.aoAbrirProcesso}
          aoVirarProcesso={podeAtribuir && p.aoVirarProcesso ? () => p.aoVirarProcesso!(chamado) : undefined}
          formulario={formulario}
          aoMudarFormulario={(d) => setFormularios((f) => ({ ...f, [chamado.numero]: d }))}
          aoSalvar={salvo}
          aoMudarPrazo={atualizado}
          aoAbrirChamado={(n) => abrir(n, 'dados')}
          aoAbrirMaquina={p.aoAbrirMaquina}
          tecnicos={p.tecnicos}
          agora={p.agora}
          quem={p.quem}
        />
        {janelaPdf}
      </>
    )
  }

  return (
    <>
      <CabecalhoPagina titulo="Chamados" subtitulo="Pedidos de suporte por período, secretaria e técnico." />
      <ListaChamados
        filtro={filtro}
        aoMudarFiltro={p.aoMudarFiltro}
        doPeriodo={doPeriodo}
        recentes={carga.recentes}
        textoPeriodo={intervalo?.texto ?? ''}
        carregando={carregando}
        erro={intervalo ? carga.erro : 'A data “De” precisa ser antes da data “Até”.'}
        tecnicos={p.tecnicos}
        agora={p.agora}
        aoVerDetalhes={(n) => abrir(n, 'dados')}
        aoAtualizar={(n) => abrir(n, 'resultado')}
        aoAbrirMaquina={p.aoAbrirMaquina}
        selecionados={selecionados}
        aoMudarSelecao={setSelecionados}
        aoGerarPdf={gerarPdfDosSelecionados}
        avisar={p.avisar}
        podeTrocarTecnico={podeAtribuir}
        aoTrocarTecnico={(n, t) => void mudarTecnico(n, t)}
        acaoNaBarra={
          podeRegistrar && (
            <button type="button" className="botao botao-principal botao-registrar" onClick={() => setRegistrando(true)} aria-expanded={registrando}>
              <svg
                width="14"
                height="14"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth="2.6"
                strokeLinecap="round"
                aria-hidden="true"
              >
                <path d="M12 5v14M5 12h14" />
              </svg>
              Registrar chamado
            </button>
          )
        }
        antesDaLista={
          !podeRegistrar ? (
            <div role="note" className="nota-sem-permissao">
              <svg
                width="18"
                height="18"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth="2"
                strokeLinecap="round"
                strokeLinejoin="round"
                aria-hidden="true"
              >
                <rect x="4" y="11" width="16" height="10" rx="2" />
                <path d="M8 11V7a4 4 0 0 1 8 0v4" />
              </svg>
              <span>
                Chamados novos são registrados pela triagem e pelos chefes de TI, a partir dos e-mails recebidos. Você pode assumir, atender e fechar
                chamados.
              </span>
            </div>
          ) : (
            registrando && (
              <FormRegistro
                quem={p.quem}
                podeEscolherTecnico={p.quem.cargo === 'Chefe de TI'}
                tecnicos={p.tecnicos}
                agora={p.agora}
                aoRegistrar={registrado}
                aoCancelar={() => setRegistrando(false)}
              />
            )
          )
        }
      />
      {janelaPdf}
    </>
  )
}

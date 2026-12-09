// Regras da tela de Chamados, copiadas da maquete e de web/docs/regras-de-negocio.md.
import type { Chamado, Prazo, StatusChamado } from '../api/chamados'
import { DIA, MINUTO, duracao, fmt, inicioDoDia, instante, isoData, noExpediente } from '../util/datas'

export type Cores = { fundo: string; texto: string }

export const CORES_STATUS: Record<StatusChamado, Cores> = {
  Aberto: { fundo: 'var(--c-fdebec)', texto: 'var(--c-8a2a27)' },
  'Em andamento': { fundo: 'var(--c-fbf3db)', texto: 'var(--c-6b4f0e)' },
  Fechado: { fundo: 'var(--c-edf3ec)', texto: 'var(--c-2f5a2b)' },
}

const CORES_URGENCIA: Record<string, Cores> = {
  Baixa: { fundo: 'var(--c-edf3ec)', texto: 'var(--c-2f5a2b)' },
  Normal: { fundo: 'var(--c-eef1f5)', texto: 'var(--c-3f4757)' },
  Alta: { fundo: 'var(--c-fbf3db)', texto: 'var(--c-6b4f0e)' },
  Urgente: { fundo: 'var(--c-fdebec)', texto: 'var(--c-8a2a27)' },
}
export const coresUrgencia = (u: string): Cores => CORES_URGENCIA[u] ?? CORES_URGENCIA.Normal

/**
 * Coluna "Min.": minutos de espera (abertos e em andamento) ou de atendimento (fechados).
 * Cor: Aberto < 2 h verde, 2–3 h âmbar, > 3 h vermelho; Em andamento azul; Fechado ou não computável cinza.
 */
export function minutosDoChamado(c: Chamado, agora: number): { minutos: number; cor: string; rotulo: string } {
  const fechado = c.status === 'Fechado'
  const fim = fechado && c.fechamento ? instante(c.fechamento.em) : agora
  const minutos = Math.max(0, Math.round((fim - instante(c.abertoEm)) / MINUTO))
  if (fechado || c.naoComputavel) return { minutos, cor: 'var(--c-677085)', rotulo: fechado ? 'tempo de atendimento' : 'não computável' }
  if (c.status === 'Em andamento') return { minutos, cor: 'var(--c-337ea9)', rotulo: 'em andamento' }
  if (minutos < 120) return { minutos, cor: 'var(--c-2f7a3a)', rotulo: 'no prazo' }
  if (minutos < 180) return { minutos, cor: 'var(--c-b7791f)', rotulo: 'atenção' }
  return { minutos, cor: 'var(--c-c4302b)', rotulo: 'atrasado' }
}

/** Em tempo de expediente, como o servidor: 45 → "45 min"; 130 → "2h10"; 360 → "1 dia útil"; 3774 → "10 dias úteis e 2h". */
export function duracaoUtil(minutos: number): string {
  if (minutos < 60) return `${minutos} min`
  if (minutos < MINUTOS_DO_DIA) {
    const h = Math.floor(minutos / 60)
    const m = minutos % 60
    return m === 0 ? `${h}h` : `${h}h${String(m).padStart(2, '0')}`
  }
  const d = Math.floor(minutos / MINUTOS_DO_DIA)
  const h = Math.floor((minutos % MINUTOS_DO_DIA) / 60)
  const dias = d === 1 ? '1 dia útil' : `${d} dias úteis`
  return h === 0 ? dias : `${dias} e ${h}h`
}

/** Um expediente inteiro (8h às 14h). */
const MINUTOS_DO_DIA = 360

/** Até 6 h úteis (um expediente) mostra quanto falta; mais que isso, o dia e a hora em que vence. */
const LIMITE_FALTA = MINUTOS_DO_DIA

/**
 * Rótulo do prazo (SLA): "vence em 3h" verde, "vence em 40 min" âmbar (1 hora útil ou menos), "atrasado 2h" vermelho,
 * "pausado" cinza; fechado: "cumprido" (cinza) ou "fora do prazo" (vermelho). O servidor calcula; a tela só mostra.
 */
export function rotuloPrazo(p: Prazo | null | undefined, urgencia: string): { texto: string; cor: string; titulo: string } | null {
  if (!p) return null
  const base = `Prazo da urgência ${urgencia}: ${duracaoUtil(p.minutos)} de expediente (seg a sex, 8h às 14h, sem feriados).`
  switch (p.situacao) {
    case 'no prazo': {
      const longe = p.restante > LIMITE_FALTA && p.venceEm
      const texto = longe ? `vence ${fmt(instante(p.venceEm!))}` : `vence em ${duracaoUtil(p.restante)}`
      return { texto, cor: 'var(--c-2f7a3a)', titulo: `${base} Faltam ${duracaoUtil(p.restante)} úteis.` }
    }
    case 'vence logo':
      return { texto: `vence em ${duracaoUtil(p.restante)}`, cor: 'var(--c-b7791f)', titulo: base }
    case 'atrasado':
      return { texto: `atrasado ${duracaoUtil(-p.restante)}`, cor: 'var(--c-c4302b)', titulo: base }
    case 'pausado':
      return { texto: 'pausado', cor: 'var(--c-677085)', titulo: `Aguardando solicitante: ${p.pausa?.motivo ?? ''} ${base}` }
    case 'cumprido':
      return { texto: 'cumprido', cor: 'var(--c-677085)', titulo: `Fechado dentro do prazo. ${base}` }
    default:
      return { texto: 'fora do prazo', cor: 'var(--c-c4302b)', titulo: `Fechado ${duracaoUtil(-p.restante)} depois do prazo. ${base}` }
  }
}

/** "Controle Interno - GABINETE" → "GABINETE" */
export const secretariaDe = (setor: string) => setor.split(' - ')[1] ?? setor

export type Periodo = 'hoje' | '7' | '30' | '90' | 'custom'

export const PERIODOS: { valor: Periodo; rotulo: string }[] = [
  { valor: 'hoje', rotulo: 'Hoje' },
  { valor: '7', rotulo: 'Últimos 7 dias' },
  { valor: '30', rotulo: 'Últimos 30 dias' },
  { valor: '90', rotulo: 'Últimos 90 dias' },
  { valor: 'custom', rotulo: 'Escolher datas…' },
]

/** As datas que vão para o servidor (de/ate) e o texto do resumo, como na maquete. */
export function intervaloDoPeriodo(p: Periodo, de: string, ate: string, agora: number): { de: string; ate: string; texto: string } | null {
  const hoje = isoData(new Date(agora))
  if (p === 'hoje') return { de: hoje, ate: hoje, texto: 'hoje' }
  if (p === 'custom') {
    if (de && ate && de > ate) return null
    return {
      de: de || '2000-01-01',
      ate: ate || hoje,
      texto: (de ? `de ${br(de)}` : 'desde o início') + (ate ? ` até ${br(ate)}` : ' até hoje'),
    }
  }
  const n = Number(p)
  return { de: isoData(new Date(inicioDoDia(agora) - (n - 1) * DIA)), ate: hoje, texto: `nos últimos ${n} dias` }
}
const br = (iso: string) => iso.split('-').reverse().join('/')

/** ↺: quantos OUTROS chamados a mesma máquina teve nos últimos 7 dias (contando a partir de agora). */
export function reincidencias(c: Chamado, recentes: Chamado[], agora: number): number {
  if (!c.nSemin) return 0
  const desde = agora - 7 * DIA
  return recentes.filter((o) => o.nSemin === c.nSemin && o.numero !== c.numero && instante(o.abertoEm) >= desde).length
}

export type Conferencia = { tipo: 'ok' | 'erro' | 'aviso' | 'info'; texto: string }

/** A caixa "Conferência do horário" do formulário de Resultado (maquete: conferir). */
export function conferirHorario(ms: number | null, abertoEm: number, agora: number): Conferencia[] {
  if (ms === null) return [{ tipo: 'erro', texto: 'Informe a data e a hora.' }]
  const saida: Conferencia[] = []
  if (ms > agora + 5 * MINUTO) saida.push({ tipo: 'erro', texto: `Está no futuro. O horário não pode ser depois de agora (${fmt(agora)}).` })
  else saida.push({ tipo: 'ok', texto: 'Não está no futuro.' })
  const inicio = Math.floor(abertoEm / MINUTO) * MINUTO
  if (ms < inicio) saida.push({ tipo: 'erro', texto: `É antes da abertura do chamado (${fmt(abertoEm)}).` })
  else saida.push({ tipo: 'ok', texto: `Depois da abertura do chamado (${fmt(abertoEm)}).` })
  if (!noExpediente(ms))
    saida.push({ tipo: 'aviso', texto: 'Fora do expediente (segunda a sexta, 8h às 14h). É só um aviso: confira se está certo.' })
  if (ms >= inicio) saida.push({ tipo: 'info', texto: `Tempo de atendimento: ${duracao(ms - abertoEm)}.` })
  return saida
}

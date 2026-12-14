import { pedir } from './cliente'

// Contrato de web/servidor/.../chamado/ChamadoController.java e Chamado.java

export type StatusChamado = 'Aberto' | 'Em andamento' | 'Fechado'
export const STATUS: StatusChamado[] = ['Aberto', 'Em andamento', 'Fechado']

export type Anotacao = { texto: string; em: string; tecnico: string }
export type Fechamento = { descricao: string; em: string; tecnico: string }

export type Chamado = {
  numero: string
  /** Vazio = sem máquina. */
  nSemin: string | null
  setor: string
  contato: string
  email: string | null
  problema: string
  descricao: string
  observacao: string | null
  tecnico: string | null
  area: string
  status: StatusChamado
  urgencia: string
  ocorrencia: string
  naoComputavel: boolean
  abertoEm: string
  andamento: Anotacao[]
  fechamento: Fechamento | null
  /** Quem registrou, "Nome (cargo)"; vazio nos chamados antigos. */
  registradoPor?: string | null
  /** Calculado pelo servidor na hora (PrazoServico.java). */
  prazo?: Prazo | null
}

export type SituacaoPrazo = 'no prazo' | 'vence logo' | 'atrasado' | 'pausado' | 'cumprido' | 'fora do prazo'

/** Prazo (SLA) por urgência, em minutos de expediente (seg a sex, 8h às 14h, sem feriados). restante < 0 = atrasado. */
export type Prazo = {
  minutos: number
  restante: number
  /** Quando vence, se ninguém pausar (só enquanto corre). */
  venceEm: string | null
  situacao: SituacaoPrazo
  /** A pausa "Aguardando solicitante" aberta. */
  pausa: { desde: string; motivo: string; quem: string } | null
}

/** Aviso do sino: vence em até 1 hora útil ou já venceu. */
export type AvisoPrazo = { numero: string; situacao: SituacaoPrazo; restante: number; texto: string }

export type PedidoResultado = {
  status: StatusChamado
  anotacao: string
  /** 2026-11-26T10:30 */
  quando: string
  tecnico: string
  /** Opcional: a movimentação de equipamento feita no atendimento (data, hora e técnico são os do formulário). */
  movimentacao?: { nSemin: string; destino: string; motivo: string } | null
  /** Opcional: "Peças usadas". Saem do estoque junto com o chamado (Técnico e Chefe de TI). Depósito null = o único do setor. */
  pecas?: { codigo: string; deposito: string | null; quantidade: number }[]
}

export type Resultado = { chamado: Chamado; avisos: string[] }

/** Chamados abertos entre `de` e `ate` (datas 2026-11-25, o dia `ate` inteiro). `status` filtra no servidor. */
export function listarChamados(de: string, ate: string, status?: StatusChamado): Promise<Chamado[]> {
  const q = new URLSearchParams({ de, ate })
  if (status) q.set('status', status)
  return pedir<Chamado[]>(`/api/chamados?${q}`)
}

export type OpcoesRegistro = { setores: string[]; problemas: string[]; areas: string[]; urgencias: string[]; ocorrencias: string[] }
export type FormularioRegistro = { proximoNumero: string; opcoes: OpcoesRegistro }
export type PedidoRegistro = {
  nSemin: string
  semMaquina: boolean
  setor: string
  contato: string
  email: string
  problema: string
  descricao: string
  observacao: string
  tecnico: string
  area: string
  urgencia: string
  ocorrencia: string
  naoComputavel: boolean
}
/** Quem registra, até existir o login (cabeçalhos X-Usuario e X-Cargo). */
export type QuemRegistra = { usuario: string; cargo: string }

/** Os cargos que registram chamado (regras de negócio, "Perfis e permissões"). */
export const PODEM_REGISTRAR = ['Triagem', 'Chefe de TI']

/** Os cargos que assumem chamado e escolhem ou trocam o técnico. */
export const PODEM_ATRIBUIR = ['Técnico', 'Chefe de TI']

const comQuem = (quem: QuemRegistra) => ({ 'Content-Type': 'application/json', 'X-Usuario': quem.usuario, 'X-Cargo': quem.cargo })

/** "Assumir chamado": quem assume vira o técnico e o chamado passa a Em andamento. */
export const assumirChamado = (numero: string, quem: QuemRegistra) =>
  pedir<Chamado>(`/api/chamados/${encodeURIComponent(numero)}/assumir`, { method: 'POST', headers: comQuem(quem) })

/** Escolhe ou troca o técnico ('' = sem técnico). */
export const trocarTecnico = (numero: string, tecnico: string, quem: QuemRegistra) =>
  pedir<Chamado>(`/api/chamados/${encodeURIComponent(numero)}/tecnico`, { method: 'PUT', headers: comQuem(quem), body: JSON.stringify({ tecnico }) })

/** "Aguardando solicitante": pausa o prazo. Técnico do chamado ou Chefe de TI. */
export const pausarPrazo = (numero: string, motivo: string, quem: QuemRegistra) =>
  pedir<Chamado>(`/api/chamados/${encodeURIComponent(numero)}/pausa`, { method: 'POST', headers: comQuem(quem), body: JSON.stringify({ motivo }) })

/** Tira a pausa: o prazo volta a contar. */
export const retomarPrazo = (numero: string, quem: QuemRegistra) =>
  pedir<Chamado>(`/api/chamados/${encodeURIComponent(numero)}/retomar`, { method: 'POST', headers: comQuem(quem) })

/** Para o sino: os chamados do técnico (todos, para o Chefe de TI) que vencem em até 1 hora útil ou já venceram. */
export const listarAvisosDePrazo = (quem: QuemRegistra) => pedir<AvisoPrazo[]>('/api/chamados/avisos-prazo', { headers: comQuem(quem) })

export const opcoesDoRegistro = () => pedir<FormularioRegistro>('/api/chamados/opcoes')

/** Registra um chamado novo. Erro de regra: ErroDaApi 422 com a lista de erros. */
export function registrarChamado(p: PedidoRegistro, quem: QuemRegistra): Promise<Chamado> {
  return pedir<Chamado>('/api/chamados', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'X-Usuario': quem.usuario, 'X-Cargo': quem.cargo },
    body: JSON.stringify(p),
  })
}

export function buscarChamado(numero: string): Promise<Chamado> {
  return pedir<Chamado>(`/api/chamados/${encodeURIComponent(numero)}`)
}

/** O formulário único da aba Resultado. Erro de regra: ErroDaApi 422 com a lista de erros. */
export function registrarResultado(numero: string, pedido: PedidoResultado, quem?: QuemRegistra): Promise<Resultado> {
  return pedir<Resultado>(`/api/chamados/${encodeURIComponent(numero)}/resultado`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...(quem ? { 'X-Usuario': quem.usuario, 'X-Cargo': quem.cargo } : {}) },
    body: JSON.stringify(pedido),
  })
}

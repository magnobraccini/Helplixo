import type { Chamado } from '../api/chamados'
import type { Rascunho } from './EditorProcesso'

/**
 * "Virar processo" (Técnico e Chefe de TI): o atendimento vira um rascunho que a pessoa revisa antes de salvar.
 * Título = o problema; o pedido, o que foi feito no andamento e a solução viram blocos.
 */
export function rascunhoDoChamado(c: Chamado): Rascunho {
  const blocos: Rascunho['blocos'] = [
    { tipo: 'HEADING', texto: 'Quando usar' },
    { tipo: 'PARAGRAPH', texto: c.descricao },
  ]
  const feito = c.andamento.map((a) => a.texto).filter((t) => t && !t.startsWith('Status:') && !t.startsWith('Técnico:') && t !== 'Assumiu o chamado.')
  if (feito.length) blocos.push({ tipo: 'HEADING', texto: 'O que foi feito' }, { tipo: 'NUMBERED_LIST', texto: feito.join('\n') })
  if (c.fechamento) blocos.push({ tipo: 'HEADING', texto: 'Solução' }, { tipo: 'PARAGRAPH', texto: c.fechamento.descricao })
  return { titulo: c.problema, pasta: null, descricao: `Feito a partir do chamado ${c.numero}.`, blocos }
}

import type { Chamado } from '../api/chamados'
import { duracao, fmt, fmtData, instante, isoData, isoHora } from '../util/datas'
import { minutosDoChamado } from './regras'

// PDF e Excel dos chamados, como na maquete (web/docs/maquete-v32.dc.html, linhas 1768 a 1798 e 2607 a 2620).
// O PDF sai pela impressão do navegador ("Salvar como PDF"); a lista sai em .csv, que o Excel abre direto.

export type FolhaPdf = { numero: string; dataHora: string; linhas: { k: string; v: string }[]; descricao: string; resultado: string }

/** Uma folha por chamado. `equipamento` é o "tipo modelo" da máquina, quando o Inventário respondeu. */
export function folhaDoChamado(c: Chamado, equipamento?: string): FolhaPdf {
  const aberto = instante(c.abertoEm)
  const f = c.fechamento
  const resultado =
    (f
      ? `Atendido em ${fmtData(instante(f.em))} às ${isoHora(new Date(instante(f.em)))} por ${f.tecnico} (tempo de atendimento: ${duracao(instante(f.em) - aberto)}).\n${f.descricao}`
      : 'Ainda não atendido.') +
    (c.andamento.length ? `\n\nAndamento:\n${c.andamento.map((a) => `• ${fmt(instante(a.em))} · ${a.tecnico}: ${a.texto}`).join('\n')}` : '')
  return {
    numero: c.numero,
    dataHora: `${fmtData(aberto)} às ${isoHora(new Date(aberto))}`,
    linhas: [
      { k: 'Nº Semin', v: c.nSemin || 'Sem máquina' },
      { k: 'Equipamento', v: equipamento || '—' },
      { k: 'Setor - Secretaria', v: c.setor },
      { k: 'Contato(s)', v: c.contato },
      { k: 'Problema', v: c.problema },
      { k: 'Urgência · Ocorrência', v: `${c.urgencia} · ${c.ocorrencia}` },
      { k: 'Técnico · Área', v: `${c.tecnico || '—'} · ${c.area}` },
      { k: 'Status', v: c.status },
      { k: 'Observação', v: c.observacao || '—' },
      { k: 'Não computável', v: c.naoComputavel ? 'Sim' : 'Não' },
    ],
    descricao: c.descricao,
    resultado,
  }
}

const COLUNAS = ['Nº', 'Nº Semin', 'Setor - Secretaria', 'Contato', 'Problema', 'Técnico', 'Status', 'Urgência', 'Data', 'Hora', 'Min.', 'Não computável']

/**
 * Texto que começa com = + - @ vira fórmula no Excel (ex.: um contato "=HIPERLINK(...)" digitado no chamado).
 * O apóstrofo na frente faz o Excel mostrar como texto. Números (como -5) continuam números.
 */
const semFormula = (v: string) => (/^[=+\-@\t\r]/.test(v) && !/^-?\d+([.,]\d+)?$/.test(v) ? `'${v}` : v)

/** Aspas só quando precisa: ponto e vírgula, aspas ou quebra de linha. */
const celula = (bruto: string) => {
  const v = semFormula(bruto)
  return /[;"\r\n]/.test(v) ? `"${v.replace(/"/g, '""')}"` : v
}

/**
 * A lista em .csv para o Excel em português: separador ";" e a marca BOM no começo,
 * que faz o Excel ler os acentos certo.
 */
export function csvDosChamados(lista: Chamado[], agora: number): string {
  const linhas = lista.map((c) => {
    const ms = instante(c.abertoEm)
    return [
      c.numero,
      c.nSemin ?? '',
      c.setor,
      c.contato,
      c.problema,
      c.tecnico ?? '',
      c.status,
      c.urgencia,
      fmtData(ms),
      isoHora(new Date(ms)),
      String(minutosDoChamado(c, agora).minutos),
      c.naoComputavel ? 'Sim' : 'Não',
    ]
  })
  return '﻿' + [COLUNAS, ...linhas].map((l) => l.map(celula).join(';')).join('\r\n') + '\r\n'
}

export const nomeDoCsv = (agora: number) => `chamados-${isoData(new Date(agora))}.csv`

/** Entrega o arquivo ao navegador, que baixa para a pasta de Downloads. */
export function baixarArquivo(nome: string, conteudo: string, tipo: string) {
  const url = URL.createObjectURL(new Blob([conteudo], { type: tipo }))
  const a = document.createElement('a')
  a.href = url
  a.download = nome
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(url)
}

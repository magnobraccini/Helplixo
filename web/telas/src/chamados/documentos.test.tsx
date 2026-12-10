import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from '../App'
import type { Chamado } from '../api/chamados'
import { ProvedorEdicao } from '../edicao/ContextoEdicao'
import { SAUDE_OK, servidorFalso } from '../teste/servidorFalso'
import { csvDosChamados, folhaDoChamado } from './documentos'

const agora = Date.now()
const hojeIso = new Date(agora - 60 * 60_000).toISOString().slice(0, 10)

const chamado = (p: Partial<Chamado>): Chamado => ({
  numero: '1', nSemin: null, setor: 'Protocolo - SEMAD', contato: 'Ana', email: null, problema: 'Impressora', descricao: 'Não imprime.',
  observacao: null, tecnico: 'Diego', area: 'Hardware', status: 'Aberto', urgencia: 'Normal', ocorrencia: 'Defeito', naoComputavel: false,
  abertoEm: `${hojeIso}T08:00:00`, andamento: [], fechamento: null, ...p,
})

describe('folha do PDF', () => {
  it('traz os dados, o resultado e o andamento', () => {
    const c = chamado({
      numero: '177001', nSemin: 'IM04', status: 'Fechado',
      fechamento: { descricao: 'Troquei o toner.', em: `${hojeIso}T09:30:00`, tecnico: 'Magno' },
      andamento: [{ texto: 'Fui ao local.', em: `${hojeIso}T09:00:00`, tecnico: 'Magno' }],
    })
    const f = folhaDoChamado(c, 'Impressora HP 107')
    expect(f.linhas).toContainEqual({ k: 'Equipamento', v: 'Impressora HP 107' })
    expect(f.linhas).toContainEqual({ k: 'Técnico · Área', v: 'Diego · Hardware' })
    expect(f.resultado).toMatch(/^Atendido em .* por Magno \(tempo de atendimento: 1 h 30 min\)\.\nTroquei o toner\./)
    expect(f.resultado).toContain('Andamento:\n• ')
    expect(folhaDoChamado(chamado({})).resultado).toBe('Ainda não atendido.')
  })
})

describe('lista em Excel (.csv)', () => {
  it('usa ponto e vírgula, começa com a marca BOM e protege textos com ; e aspas', () => {
    const csv = csvDosChamados([chamado({ numero: '9', problema: 'Rede; lenta', contato: 'Ana "Aninha"' })], agora)
    expect(csv.startsWith('﻿Nº;Nº Semin;Setor - Secretaria;')).toBe(true)
    const linha = csv.split('\r\n')[1]
    expect(linha).toContain(';"Ana ""Aninha""";"Rede; lenta";Diego;Aberto;Normal;')
    expect(csv.endsWith('\r\n')).toBe(true)
  })

  it('não deixa um texto digitado virar fórmula do Excel', () => {
    const csv = csvDosChamados([chamado({ numero: '9', contato: '=HIPERLINK("http://x";"clique")', problema: '@SOMA(1;2)' })], agora)
    const linha = csv.split('\r\n')[1]
    expect(linha).toContain(';"\'=HIPERLINK(""http://x"";""clique"")";"\'@SOMA(1;2)";')
    expect(linha).not.toMatch(/;=/)
  })
})

describe('PDF e Excel na tela de Chamados', () => {
  const CHAMADOS = [chamado({ numero: '177001', nSemin: 'IM04' }), chamado({ numero: '177002', problema: 'Sem internet' })]

  beforeEach(() => {
    window.localStorage.clear()
    window.sessionStorage.clear()
    servidorFalso({
      ...SAUDE_OK,
      'GET /api/calendario': () => ({ corpo: [] }),
      'GET /api/calendario/lembretes': () => ({ corpo: [] }),
      'GET /api/chamados': () => ({ corpo: CHAMADOS }),
      'GET /api/chamados/177001': () => ({ corpo: CHAMADOS[0] }),
      'GET /api/inventario/IM04': () => ({ corpo: { maquina: { tipo: 'Impressora', modelo: 'HP 107' }, office: {}, garantia: {}, historico: [] } }),
    })
  })
  afterEach(() => vi.unstubAllGlobals())

  async function irParaChamados() {
    render(
      <ProvedorEdicao>
        <App />
      </ProvedorEdicao>,
    )
    await userEvent.click(within(screen.getByRole('navigation', { name: 'Seções' })).getByRole('button', { name: /Chamados/ }))
    await screen.findByRole('checkbox', { name: 'Selecionar chamado 177001' })
  }

  it('marcar chamados libera o PDF dos selecionados, com uma folha por chamado', async () => {
    await irParaChamados()
    const gerar = screen.getByRole('button', { name: 'Gerar PDF dos selecionados' })
    expect(gerar).toBeDisabled()
    expect(screen.getByText('Marque chamados para gerar PDF')).toBeInTheDocument()

    await userEvent.click(screen.getByRole('checkbox', { name: 'Selecionar todos os chamados da lista' }))
    expect(screen.getByText('2 selecionado(s)')).toBeInTheDocument()
    await userEvent.click(gerar)

    const janela = screen.getByRole('dialog', { name: 'PDF de 2 chamados' })
    expect(within(janela).getAllByRole('article')).toHaveLength(2)
    // O equipamento vem do Inventário.
    expect(await within(janela).findByText('Impressora HP 107')).toBeInTheDocument()

    const imprimir = vi.spyOn(window, 'print').mockImplementation(() => {})
    await userEvent.click(within(janela).getByRole('button', { name: 'Baixar PDF' }))
    expect(imprimir).toHaveBeenCalledOnce()
    await userEvent.click(within(janela).getByRole('button', { name: 'Fechar' }))
    expect(screen.queryByRole('dialog', { name: 'PDF de 2 chamados' })).not.toBeInTheDocument()
  })

  it('a ficha do chamado gera o PDF só dele', async () => {
    await irParaChamados()
    await userEvent.click(screen.getAllByRole('button', { name: 'Ver detalhes' })[0])
    await userEvent.click(await screen.findByRole('button', { name: 'Gerar PDF' }))
    expect(within(screen.getByRole('dialog', { name: 'PDF do chamado 177001' })).getAllByRole('article')).toHaveLength(1)
  })

  it('"Lista em Excel" baixa o .csv com os chamados da lista', async () => {
    const criar = vi.fn((_b: Blob) => 'blob:lista')
    vi.stubGlobal('URL', Object.assign(URL, { createObjectURL: criar, revokeObjectURL: vi.fn() }))
    const clique = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
    await irParaChamados()

    await userEvent.click(screen.getByRole('button', { name: 'Lista em Excel' }))
    expect(clique).toHaveBeenCalledOnce()
    const texto = await criar.mock.calls[0][0].text()
    expect(texto.split('\r\n').filter(Boolean)).toHaveLength(3)
    expect(await screen.findByText('Lista com 2 chamado(s) baixada para abrir no Excel.')).toBeInTheDocument()
  })
})

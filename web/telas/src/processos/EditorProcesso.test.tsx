import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Chamado } from '../api/chamados'
import type { DetalheProcesso, NoPasta } from '../api/processos'
import { SAUDE_OK, servidorFalso } from '../teste/servidorFalso'
import { EditorProcesso } from './EditorProcesso'
import { NovaPasta } from './NovaPasta'
import { rascunhoDoChamado } from './rascunho'
import { urlDaImagem } from '../api/processos'

afterEach(() => vi.unstubAllGlobals())

const PASTAS: NoPasta[] = [{ id: 'f1', nome: 'Impressoras', total: 1, processos: [], pastas: [{ id: 'f2', nome: 'HP', total: 1, processos: [], pastas: [] }] }]
const DETALHE: DetalheProcesso = {
  caminho: ['Impressoras', 'HP'],
  processo: {
    id: 'p1', pasta: 'f2', titulo: 'Configurar impressora de rede', descricao: null, objetivo: null, preRequisitos: null, responsavel: 'Magno',
    categoria: null, tags: ['impressora'], passos: [], observacoes: null, links: [], criadoEm: null, atualizadoEm: null,
    conteudo: [
      { id: 'b1', tipo: 'HEADING', texto: 'Antes', url: null, negrito: false, italico: false, sublinhado: false },
      { id: 'b2', tipo: 'PARAGRAPH', texto: 'Ligue a impressora.', url: null, negrito: false, italico: false, sublinhado: false },
    ],
  },
}

function editor(extra: Partial<Parameters<typeof EditorProcesso>[0]> = {}) {
  const aoSalvar = vi.fn()
  render(<EditorProcesso existente={null} pastas={PASTAS} editando chave="k1" usuario="Magno" aoSalvar={aoSalvar} aoCancelar={vi.fn()} {...extra} />)
  return aoSalvar
}

describe('editor de processo', () => {
  it('novo: título, pasta (com o caminho), blocos e a chave de edição', async () => {
    const { pedidos } = servidorFalso({ ...SAUDE_OK, 'POST /api/processos': () => ({ status: 201, corpo: DETALHE }) })
    const aoSalvar = editor()
    const form = screen.getByRole('form', { name: 'Novo processo' })

    await userEvent.type(within(form).getByLabelText('Título *'), 'Trocar toner')
    await userEvent.selectOptions(within(form).getByLabelText('Pasta'), 'Impressoras › HP')
    await userEvent.type(within(form).getByLabelText('Tags'), 'toner, impressora')
    await userEvent.type(within(form).getByLabelText('Texto do bloco 1'), 'Abra a tampa.')
    await userEvent.click(within(form).getByRole('button', { name: '+ Bloco' }))
    await userEvent.selectOptions(within(form).getByLabelText('Tipo do bloco 2'), 'LINK')
    await userEvent.type(within(form).getByLabelText('Endereço do bloco 2'), 'https://exemplo.gov.br')
    await userEvent.click(within(form).getByRole('button', { name: 'Criar processo' }))

    expect(aoSalvar).toHaveBeenCalledWith(DETALHE, 'Processo criado: Configurar impressora de rede.')
    const envio = pedidos.find((p) => p.metodo === 'POST')!
    expect(envio.cabecalhos['x-chave-edicao']).toBe('k1')
    expect(envio.corpo).toMatchObject({
      titulo: 'Trocar toner',
      pasta: 'f2',
      tags: ['toner', 'impressora'],
      conteudo: [
        { tipo: 'PARAGRAPH', texto: 'Abra a tampa.', url: null },
        { tipo: 'LINK', texto: '', url: 'https://exemplo.gov.br' },
      ],
    })
    // Processo novo: anexos só depois de salvar.
    expect(within(form).getByText('Salve o processo para poder anexar arquivos.')).toBeInTheDocument()
  })

  it('editar: carrega os blocos, troca a ordem e manda PUT; erros do servidor aparecem', async () => {
    const { pedidos } = servidorFalso({
      ...SAUDE_OK,
      'GET /api/processos/p1/anexos': () => ({ corpo: [] }),
      'PUT /api/processos/p1': () => ({ status: 422, corpo: { erros: ['Bloco 1: escreva o texto (ou apague o bloco).'] } }),
    })
    editor({ existente: DETALHE })
    const form = screen.getByRole('form', { name: 'Editar Configurar impressora de rede' })
    expect(within(form).getByLabelText('Texto do bloco 1')).toHaveValue('Antes')

    await userEvent.click(within(form).getByRole('button', { name: 'Descer o bloco 1' }))
    expect(within(form).getByLabelText('Texto do bloco 1')).toHaveValue('Ligue a impressora.')
    await userEvent.click(within(form).getByRole('button', { name: 'Salvar' }))

    expect(await within(form).findByRole('alert')).toHaveTextContent('Bloco 1: escreva o texto')
    expect((pedidos.find((p) => p.metodo === 'PUT')!.corpo as { conteudo: { id: string }[] }).conteudo.map((b) => b.id)).toEqual(['b2', 'b1'])
  })

  it('anexo de imagem pode virar bloco do conteúdo', async () => {
    const anexo = { id: 'a1', processo: 'p1', nome: 'tela.png', categoria: 'imagem', tamanho: 2048, quem: 'Magno', em: '2026-11-30T09:00:00' }
    const { pedidos } = servidorFalso({
      ...SAUDE_OK,
      'GET /api/processos/p1/anexos': () => ({ corpo: [] }),
      'POST /api/processos/p1/anexos': () => ({ status: 201, corpo: anexo }),
    })
    editor({ existente: DETALHE })
    const form = screen.getByRole('form', { name: 'Editar Configurar impressora de rede' })
    await userEvent.upload(within(form).getByLabelText('Enviar arquivo'), new File(['png'], 'tela.png', { type: 'image/png' }))

    await userEvent.click(await within(form).findByRole('button', { name: 'Usar no conteúdo' }))
    expect(within(form).getByLabelText('Imagem do bloco 3')).toHaveValue('/api/processos/p1/anexos/a1')
    const envio = pedidos.find((p) => p.metodo === 'POST')!
    expect(envio.cabecalhos['x-usuario']).toBe('Magno')
  })

  it('sem modo edição, avisa e não deixa salvar', () => {
    servidorFalso({ ...SAUDE_OK })
    editor({ editando: false })
    expect(screen.getByRole('note')).toHaveTextContent('ligue o modo edição')
    expect(screen.getByRole('button', { name: 'Criar processo' })).toBeDisabled()
  })
})

describe('nova pasta', () => {
  it('cria dentro da pasta escolhida', async () => {
    const { pedidos } = servidorFalso({ ...SAUDE_OK, 'POST /api/processos/pastas': () => ({ status: 201, corpo: { id: 'n', pastaPai: 'f1', nome: 'Canon' } }) })
    const aoCriar = vi.fn()
    render(<NovaPasta pastas={PASTAS} chave="k1" aoCriar={aoCriar} aoCancelar={vi.fn()} />)
    await userEvent.type(screen.getByLabelText('Nome *'), 'Canon')
    await userEvent.selectOptions(screen.getByLabelText('Dentro de'), 'Impressoras')
    await userEvent.click(screen.getByRole('button', { name: 'Criar pasta' }))
    expect(aoCriar).toHaveBeenCalledWith('Canon')
    expect(pedidos[0].corpo).toEqual({ nome: 'Canon', pastaPai: 'f1' })
  })
})

describe('virar processo e imagens', () => {
  it('o rascunho usa o problema, o pedido, o andamento e a solução', () => {
    const c = {
      numero: '177449', problema: 'Impressora', descricao: 'Não imprime.',
      andamento: [{ texto: 'Assumiu o chamado.', em: '', tecnico: 'D' }, { texto: 'Limpei a fila.', em: '', tecnico: 'D' }],
      fechamento: { descricao: 'Troquei o toner.', em: '', tecnico: 'D' },
    } as unknown as Chamado
    const r = rascunhoDoChamado(c)
    expect(r.titulo).toBe('Impressora')
    expect(r.descricao).toBe('Feito a partir do chamado 177449.')
    expect(r.blocos.map((b) => b.texto)).toEqual(['Quando usar', 'Não imprime.', 'O que foi feito', 'Limpei a fila.', 'Solução', 'Troquei o toner.'])
  })

  it('imagens do Helplixo atual passam pelo endereço protegido; anexos vão direto', () => {
    expect(urlDaImagem('anexos/tela.png')).toBe('/api/processos/imagem?caminho=anexos%2Ftela.png')
    expect(urlDaImagem('/api/processos/p1/anexos/a1')).toBe('/api/processos/p1/anexos/a1')
  })
})

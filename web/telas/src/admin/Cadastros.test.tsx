import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { ListaAdmin } from '../api/cadastros'
import { servidorFalso } from '../teste/servidorFalso'
import { TelaAdmin } from './TelaAdmin'

afterEach(() => vi.unstubAllGlobals())

const RAFAEL = { login: 'rafael', nome: 'Rafael', cargo: 'Chefe de TI', administrador: true }

const LISTAS: ListaAdmin[] = [
  {
    lista: 'setor',
    nome: 'Setores',
    itens: [
      { lista: 'setor', nome: 'Protocolo - SEAD', ativo: true, ordem: 0 },
      { lista: 'setor', nome: 'Antigo - SEAD', ativo: false, ordem: 1 },
    ],
  },
  { lista: 'problema', nome: 'Problemas', itens: [{ lista: 'problema', nome: 'Impressora', ativo: true, ordem: 0 }] },
  { lista: 'area', nome: 'Áreas', itens: [] },
  { lista: 'ocorrencia', nome: 'Ocorrências', itens: [] },
]

async function abrir() {
  render(<TelaAdmin usuario={RAFAEL} aoSair={() => {}} />)
  await userEvent.click(screen.getByRole('tab', { name: 'Cadastros' }))
  await screen.findByText('Protocolo - SEAD')
}

describe('Cadastros no Helplixo Admin', () => {
  it('mostra a lista escolhida; desativados só ao marcar; adicionar e desativar vão ao servidor', async () => {
    const { pedidos } = servidorFalso({
      'GET /api/admin/usuarios': () => ({ corpo: [] }),
      'GET /api/admin/cadastros': () => ({ corpo: LISTAS }),
      'POST /api/admin/cadastros': () => ({ status: 201, corpo: { lista: 'setor', nome: 'Almoxarifado - SEAD', ativo: true, ordem: 2 } }),
      'POST /api/admin/cadastros/desativar': () => ({ corpo: { lista: 'setor', nome: 'Protocolo - SEAD', ativo: false, ordem: 0 } }),
      'POST /api/admin/cadastros/reativar': () => ({ corpo: { lista: 'setor', nome: 'Antigo - SEAD', ativo: true, ordem: 1 } }),
    })
    await abrir()
    expect(screen.getByRole('tab', { name: /Setores/ })).toHaveTextContent('Setores 1')
    expect(screen.queryByText('Antigo - SEAD')).not.toBeInTheDocument()
    await userEvent.click(screen.getByLabelText(/Mostrar desativados \(1\)/))
    await userEvent.click(within(screen.getByText('Antigo - SEAD').closest('tr')!).getByRole('button', { name: 'Reativar Antigo - SEAD' }))
    expect(pedidos.at(-2)).toMatchObject({ metodo: 'POST', url: '/api/admin/cadastros/reativar', corpo: { lista: 'setor', nome: 'Antigo - SEAD' } })

    await userEvent.type(screen.getByLabelText('Novo item em Setores'), 'Almoxarifado - SEAD')
    await userEvent.click(screen.getByRole('button', { name: 'Adicionar' }))
    expect(await screen.findByRole('status')).toHaveTextContent('Almoxarifado - SEAD entrou em Setores.')
    expect(screen.getByLabelText('Novo item em Setores')).toHaveValue('')
    expect(pedidos.find((p) => p.url === '/api/admin/cadastros' && p.metodo === 'POST')!.corpo).toEqual({ lista: 'setor', nome: 'Almoxarifado - SEAD' })

    await userEvent.click(screen.getByRole('button', { name: 'Desativar Protocolo - SEAD' }))
    expect(await screen.findByRole('status')).toHaveTextContent('Protocolo - SEAD foi desativado.')

    await userEvent.click(screen.getByRole('tab', { name: /Problemas/ }))
    expect(screen.getByText('Impressora')).toBeInTheDocument()
    expect(screen.getByLabelText('Novo item em Problemas')).toBeInTheDocument()
  })

  it('a recusa do servidor aparece e o texto digitado fica', async () => {
    servidorFalso({
      'GET /api/admin/usuarios': () => ({ corpo: [] }),
      'GET /api/admin/cadastros': () => ({ corpo: LISTAS }),
      'POST /api/admin/cadastros': () => ({ status: 422, corpo: { erros: ['Use o formato Setor - Secretaria (ex.: Protocolo - SEAD).'] } }),
    })
    await abrir()
    await userEvent.type(screen.getByLabelText('Novo item em Setores'), 'Almoxarifado')
    await userEvent.click(screen.getByRole('button', { name: 'Adicionar' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Use o formato Setor - Secretaria')
    expect(screen.getByLabelText('Novo item em Setores')).toHaveValue('Almoxarifado')
  })
})

import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Evento } from '../api/trilha'
import { servidorFalso } from '../teste/servidorFalso'
import { TelaAdmin } from './TelaAdmin'

afterEach(() => vi.unstubAllGlobals())

const RAFAEL = { login: 'rafael', nome: 'Rafael', cargo: 'Chefe de TI', administrador: true }

const evento = (id: number, parcial: Partial<Evento> = {}): Evento => ({
  id,
  em: '2026-12-09T10:30:00',
  quem: 'Rafael',
  cargo: 'Chefe de TI',
  tipo: 'usuario',
  acao: 'editou o login',
  objeto: 'joana.silva',
  detalhe: 'cargo: Triagem → Técnico',
  ...parcial,
})

describe('Trilha de auditoria no Helplixo Admin', () => {
  it('mostra quem fez o quê e quando; filtra pelo assunto e pela busca; busca os mais antigos', async () => {
    const { pedidos } = servidorFalso({
      'GET /api/admin/usuarios': () => ({ corpo: [] }),
      'GET /api/admin/trilha': (p) =>
        p.url.includes('antes=')
          ? { corpo: { eventos: [evento(1, { acao: 'criou o login', detalhe: null })], mais: false } }
          : { corpo: { eventos: [evento(3), evento(2, { tipo: 'anexo', acao: 'anexou', objeto: 'chamado 177457', quem: 'Lúcia', cargo: 'Triagem' })], mais: true } },
    })
    render(<TelaAdmin usuario={RAFAEL} aoSair={() => {}} />)
    await userEvent.click(screen.getByRole('tab', { name: 'Trilha de auditoria' }))
    expect(screen.getByRole('tab', { name: 'Trilha de auditoria' })).toHaveAttribute('aria-selected', 'true')
    expect(screen.queryByRole('button', { name: 'Novo login' })).not.toBeInTheDocument()

    const linha = (await screen.findByText('joana.silva')).closest('tr')!
    expect(linha).toHaveTextContent('09/12/2026 10:30')
    expect(linha).toHaveTextContent('RafaelChefe de TI')
    expect(linha).toHaveTextContent('cargo: Triagem → Técnico')
    expect(screen.getByText('chamado 177457').closest('tr')!).toHaveTextContent('anexouAnexos')

    await userEvent.click(screen.getByRole('button', { name: 'Mostrar mais antigos' }))
    expect(await screen.findByText('criou o login')).toBeInTheDocument()
    expect(within(screen.getByText('criou o login').closest('tr')!).getByText('—')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Mostrar mais antigos' })).not.toBeInTheDocument()
    expect(pedidos.at(-1)!.url).toBe('/api/admin/trilha?antes=2')

    await userEvent.selectOptions(screen.getByLabelText('Assunto'), 'Anexos')
    await userEvent.type(screen.getByLabelText('Procurar na trilha'), '177457')
    await vi.waitFor(() => expect(pedidos.at(-1)!.url).toBe('/api/admin/trilha?tipo=anexo&q=177457'))
  })

  it('o erro do servidor aparece no lugar da lista', async () => {
    servidorFalso({
      'GET /api/admin/usuarios': () => ({ corpo: [] }),
      'GET /api/admin/trilha': () => ({ status: 403, corpo: { erros: ['Este login não tem acesso ao Helplixo Admin.'] } }),
    })
    render(<TelaAdmin usuario={RAFAEL} aoSair={() => {}} />)
    await userEvent.click(screen.getByRole('tab', { name: 'Trilha de auditoria' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Este login não tem acesso ao Helplixo Admin.')
  })
})

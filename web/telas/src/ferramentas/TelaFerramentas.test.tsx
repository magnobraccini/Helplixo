import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import App from '../App'
import { ProvedorEdicao } from '../edicao/ContextoEdicao'
import { SAUDE_OK, servidorFalso } from '../teste/servidorFalso'
import { TelaFerramentas } from './TelaFerramentas'

afterEach(() => vi.restoreAllMocks())

describe('ferramentas', () => {
  it('a aba mostra o aviso e as ferramentas de exemplo', async () => {
    servidorFalso({ ...SAUDE_OK, 'GET /api/calendario/lembretes': () => ({ corpo: [] }), 'GET /api/chamados': () => ({ corpo: [] }), 'GET /api/calendario': () => ({ corpo: [] }) })
    render(
      <ProvedorEdicao>
        <App />
      </ProvedorEdicao>,
    )
    await userEvent.click(within(screen.getByRole('navigation', { name: 'Seções' })).getByRole('button', { name: /Ferramentas/ }))

    expect(screen.getByRole('heading', { level: 1, name: 'Ferramentas' })).toBeInTheDocument()
    expect(screen.getByRole('note')).toHaveTextContent('ajudante')
    const lista = screen.getByRole('list', { name: 'Ferramentas' })
    expect(within(lista).getAllByRole('listitem')).toHaveLength(3)
    expect(within(lista).getByText('mstsc /v:NOME-DO-PC')).toBeInTheDocument()
    vi.unstubAllGlobals()
  })

  it('"Copiar" põe o comando na área de transferência e avisa', async () => {
    const avisar = vi.fn()
    const usuario = userEvent.setup()
    render(<TelaFerramentas avisar={avisar} ferramentas={[{ nome: 'Renovar IP', descricao: 'DHCP.', comando: 'ipconfig /renew' }]} />)
    const escrever = vi.spyOn(navigator.clipboard, 'writeText').mockResolvedValue()

    await usuario.click(screen.getByRole('button', { name: 'Copiar o comando de Renovar IP' }))
    expect(escrever).toHaveBeenCalledWith('ipconfig /renew')
    expect(avisar).toHaveBeenCalledWith('Comando copiado: ipconfig /renew')
  })

  it('se o navegador recusar a cópia, diz como copiar à mão', async () => {
    const avisar = vi.fn()
    const usuario = userEvent.setup()
    render(<TelaFerramentas avisar={avisar} ferramentas={[{ nome: 'Renovar IP', descricao: 'DHCP.', comando: 'ipconfig /renew' }]} />)
    vi.spyOn(navigator.clipboard, 'writeText').mockRejectedValue(new Error('sem permissão'))

    await usuario.click(screen.getByRole('button', { name: 'Copiar o comando de Renovar IP' }))
    expect(avisar).toHaveBeenCalledWith('Não foi possível copiar. Selecione o comando e use Ctrl C.')
  })
})

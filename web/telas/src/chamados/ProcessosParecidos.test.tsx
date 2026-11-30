import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { SAUDE_OK, servidorFalso } from '../teste/servidorFalso'
import { ProcessosParecidos } from './ProcessosParecidos'

afterEach(() => vi.unstubAllGlobals())

describe('processos parecidos', () => {
  it('manda o texto do chamado e mostra caminho e palavras em comum; clicar abre o processo', async () => {
    const { pedidos } = servidorFalso({
      ...SAUDE_OK,
      'GET /api/processos/parecidos': () => ({
        corpo: [{ id: 'p3', titulo: 'Configurar SIGEM para abrir PDF e XLS', caminho: 'Sistemas › Sistema da Folha', palavras: ['sigem', 'pdf'] }],
      }),
    })
    const aoAbrirProcesso = vi.fn()
    render(<ProcessosParecidos texto="Sistema da Folha SIGEM não abre PDF" aoAbrirProcesso={aoAbrirProcesso} />)

    const botao = await screen.findByRole('button', { name: /Configurar SIGEM/ })
    expect(botao).toHaveTextContent('Sistemas › Sistema da Folha · Palavras em comum: sigem, pdf')
    expect(new URL(pedidos[0].url, 'http://x').searchParams.get('texto')).toBe('Sistema da Folha SIGEM não abre PDF')
    await userEvent.click(botao)
    expect(aoAbrirProcesso).toHaveBeenCalledWith('p3')
  })

  it('sem parecidos, diz que ainda não há', async () => {
    servidorFalso({ ...SAUDE_OK, 'GET /api/processos/parecidos': () => ({ corpo: [] }) })
    render(<ProcessosParecidos texto="Mouse" aoAbrirProcesso={vi.fn()} />)
    expect(await screen.findByText('Nenhum processo parecido ainda.')).toBeInTheDocument()
  })
})

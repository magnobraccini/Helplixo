import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { servidorFalso } from '../teste/servidorFalso'
import { TrocarSenha } from './TrocarSenha'

afterEach(() => vi.unstubAllGlobals())

async function preencher(atual: string, nova: string, repetir: string) {
  await userEvent.click(screen.getByRole('button', { name: 'Trocar senha' }))
  await userEvent.type(screen.getByLabelText('Senha atual'), atual)
  await userEvent.type(screen.getByLabelText('Senha nova'), nova)
  await userEvent.type(screen.getByLabelText('Repita a senha nova'), repetir)
  await userEvent.click(screen.getByRole('button', { name: 'Trocar' }))
}

describe('trocar a própria senha', () => {
  it('manda a atual e a nova ao servidor e avisa que trocou', async () => {
    const { pedidos } = servidorFalso({ 'POST /api/sessao/senha': () => ({ status: 204 }) })
    render(<TrocarSenha />)
    await preencher('senha-do-teste-unitario', 'nova-senha-123', 'nova-senha-123')

    expect(await screen.findByText('Senha trocada. Use a nova na próxima entrada.')).toBeInTheDocument()
    expect(pedidos[0].corpo).toEqual({ atual: 'senha-do-teste-unitario', nova: 'nova-senha-123' })
    expect(screen.queryByLabelText('Senha atual')).not.toBeInTheDocument()
  })

  it('repetição diferente ou senha curta nem chegam ao servidor', async () => {
    const { pedidos } = servidorFalso({})
    render(<TrocarSenha />)
    await preencher('senha-do-teste-unitario', 'nova-senha-123', 'outra-coisa-123')
    expect(screen.getByRole('alert')).toHaveTextContent('A repetição não é igual à senha nova.')

    await userEvent.clear(screen.getByLabelText('Senha nova'))
    await userEvent.type(screen.getByLabelText('Senha nova'), 'curta')
    await userEvent.click(screen.getByRole('button', { name: 'Trocar' }))
    expect(screen.getByRole('alert')).toHaveTextContent('pelo menos 8 letras')
    expect(pedidos).toHaveLength(0)
  })

  it('mostra o erro do servidor (senha atual errada)', async () => {
    servidorFalso({ 'POST /api/sessao/senha': () => ({ status: 422, corpo: { erros: ['A senha atual está errada.'] } }) })
    render(<TrocarSenha />)
    await preencher('errada-123', 'nova-senha-123', 'nova-senha-123')
    expect(await screen.findByRole('alert')).toHaveTextContent('A senha atual está errada.')
  })
})

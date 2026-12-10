import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { pedir, usarSessao } from '../api/cliente'
import { SAUDE_OK, servidorFalso } from '../teste/servidorFalso'
import { Portaria } from './Portaria'

const SESSAO = { chave: 'k-sessao', validaAte: '2999-01-01T00:00:00Z', usuario: { login: 'lucia', nome: 'Lúcia', cargo: 'Triagem' } }

beforeEach(() => window.sessionStorage.clear())
afterEach(() => {
  vi.unstubAllGlobals()
  usarSessao(null)
})

function abrir() {
  render(
    <Portaria>
      {(u, aoSair) => (
        <div>
          <p>Olá, {u.nome} ({u.cargo})</p>
          <button type="button" onClick={aoSair}>
            Sair
          </button>
        </div>
      )}
    </Portaria>,
  )
}

describe('portaria (login)', () => {
  it('entra com usuário e senha, guarda só a chave e passa a mandá-la em todo pedido', async () => {
    const { pedidos } = servidorFalso({ ...SAUDE_OK, 'POST /api/sessao/entrar': () => ({ corpo: SESSAO }) })
    abrir()
    await userEvent.type(screen.getByLabelText('Usuário'), 'lucia')
    await userEvent.type(screen.getByLabelText('Senha'), 'senha-do-teste-unitario')
    await userEvent.click(screen.getByRole('button', { name: 'Entrar' }))

    expect(await screen.findByText('Olá, Lúcia (Triagem)')).toBeInTheDocument()
    expect(pedidos[0].corpo).toEqual({ usuario: 'lucia', senha: 'senha-do-teste-unitario' })
    // A senha nunca é guardada; a chave fica só até fechar o navegador.
    const guardado = window.sessionStorage.getItem('helplixo-sessao')!
    expect(guardado).not.toContain('senha-do-teste-unitario')
    expect(JSON.parse(guardado).chave).toBe('k-sessao')
    await pedir('/api/saude')
    expect(pedidos.at(-1)!.cabecalhos['authorization']).toBe('Bearer k-sessao')
  })

  it('usuário ou senha errados mostram o erro do servidor e limpam a senha', async () => {
    servidorFalso({ ...SAUDE_OK, 'POST /api/sessao/entrar': () => ({ status: 401, corpo: { erros: ['Usuário ou senha incorretos.'] } }) })
    abrir()
    await userEvent.type(screen.getByLabelText('Usuário'), 'lucia')
    await userEvent.type(screen.getByLabelText('Senha'), 'errada')
    await userEvent.click(screen.getByRole('button', { name: 'Entrar' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Usuário ou senha incorretos.')
    expect(screen.getByLabelText('Senha')).toHaveValue('')
  })

  it('com sessão guardada, entra direto; se o servidor disser 401, volta para a entrada', async () => {
    window.sessionStorage.setItem('helplixo-sessao', JSON.stringify(SESSAO))
    servidorFalso({ ...SAUDE_OK, 'GET /api/sessao': () => ({ corpo: SESSAO.usuario }), 'GET /api/chamados': () => ({ status: 401, corpo: { erros: ['Entre com seu usuário e senha.'] } }) })
    abrir()
    expect(await screen.findByText('Olá, Lúcia (Triagem)')).toBeInTheDocument()

    await pedir('/api/chamados').catch(() => {})
    expect(await screen.findByText('Sua sessão terminou. Entre de novo.')).toBeInTheDocument()
    expect(window.sessionStorage.getItem('helplixo-sessao')).toBeNull()
  })

  it('sair encerra no servidor e volta para a entrada', async () => {
    window.sessionStorage.setItem('helplixo-sessao', JSON.stringify(SESSAO))
    const { pedidos } = servidorFalso({ ...SAUDE_OK, 'GET /api/sessao': () => ({ corpo: SESSAO.usuario }), 'POST /api/sessao/sair': () => ({ status: 204 }) })
    abrir()
    await userEvent.click(await screen.findByRole('button', { name: 'Sair' }))
    expect(await screen.findByText('Você saiu. Até logo!')).toBeInTheDocument()
    expect(pedidos.some((p) => p.url === '/api/sessao/sair')).toBe(true)
  })

  it('com senha temporária, só deixa trocar a senha; depois de trocar, entra no sistema', async () => {
    const TEMP = { ...SESSAO, usuario: { ...SESSAO.usuario, trocarSenha: true } }
    const { pedidos } = servidorFalso({ ...SAUDE_OK, 'POST /api/sessao/entrar': () => ({ corpo: TEMP }), 'POST /api/sessao/senha': () => ({ status: 204 }) })
    abrir()
    await userEvent.type(screen.getByLabelText('Usuário'), 'lucia')
    await userEvent.type(screen.getByLabelText('Senha'), 'abcd-efgh-jkmn')
    await userEvent.click(screen.getByRole('button', { name: 'Entrar' }))

    expect(await screen.findByRole('heading', { name: 'Escolha a sua senha' })).toBeInTheDocument()
    expect(screen.queryByText(/Olá, Lúcia (Triagem)/)).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Cancelar' })).not.toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('Senha temporária'), 'abcd-efgh-jkmn')
    await userEvent.type(screen.getByLabelText('Senha nova'), 'senha-da-lucia')
    await userEvent.type(screen.getByLabelText('Repita a senha nova'), 'senha-da-lucia')
    await userEvent.click(screen.getByRole('button', { name: 'Trocar' }))

    expect(await screen.findByText('Olá, Lúcia (Triagem)')).toBeInTheDocument()
    expect(pedidos.find((p) => p.url === '/api/sessao/senha')!.corpo).toEqual({ atual: 'abcd-efgh-jkmn', nova: 'senha-da-lucia' })
    expect(JSON.parse(window.sessionStorage.getItem('helplixo-sessao')!).usuario.trocarSenha).toBe(false)
  })
})

import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { LinhaConta } from '../api/admin'
import { servidorFalso } from '../teste/servidorFalso'
import { TelaAdmin } from './TelaAdmin'

afterEach(() => vi.unstubAllGlobals())

const RAFAEL = { login: 'rafael', nome: 'Rafael', cargo: 'Chefe de TI', administrador: true }
const CONTAS: LinhaConta[] = [
  { login: 'diego', nome: 'Diego', cargo: 'Técnico', email: 'diego@prefeitura.exemplo', administrador: false, ativo: true, senhaTemporaria: false },
  { login: 'lucia', nome: 'Lúcia', cargo: 'Triagem', email: null, administrador: false, ativo: false, senhaTemporaria: false },
  { login: 'rafael', nome: 'Rafael', cargo: 'Chefe de TI', email: null, administrador: true, ativo: true, senhaTemporaria: false },
]

describe('Helplixo Admin', () => {
  it('quem não é administrador vê só o aviso, sem pedir a lista ao servidor', () => {
    const { pedidos } = servidorFalso({})
    render(<TelaAdmin usuario={{ login: 'lucia', nome: 'Lúcia', cargo: 'Triagem' }} aoSair={() => {}} />)
    expect(screen.getByRole('alert')).toHaveTextContent('Este login não tem acesso ao Helplixo Admin.')
    expect(pedidos).toHaveLength(0)
  })

  it('lista os logins ativos; desativados só ao marcar; o próprio login não tem Desativar', async () => {
    servidorFalso({ 'GET /api/admin/usuarios': () => ({ corpo: CONTAS }) })
    render(<TelaAdmin usuario={RAFAEL} aoSair={() => {}} />)
    expect(await screen.findByText('diego')).toBeInTheDocument()
    expect(screen.queryByText('lucia')).not.toBeInTheDocument()
    await userEvent.click(screen.getByLabelText(/Mostrar desativados/))
    expect(screen.getByText('lucia').closest('tr')!).toHaveTextContent('Desativado')
    const linhaRafael = screen.getByText('rafael').closest('tr')!
    expect(within(linhaRafael).queryByRole('button', { name: 'Desativar' })).not.toBeInTheDocument()
  })

  it('criar mostra a senha temporária uma vez; fechar esquece', async () => {
    const { pedidos } = servidorFalso({
      'GET /api/admin/usuarios': () => ({ corpo: CONTAS }),
      'POST /api/admin/usuarios': () => ({
        status: 201,
        corpo: { conta: { ...CONTAS[0], login: 'joana', nome: 'Joana', senhaTemporaria: true }, senhaTemporaria: 'k7mq-x4hp-9tdw' },
      }),
    })
    render(<TelaAdmin usuario={RAFAEL} aoSair={() => {}} />)
    await userEvent.click(await screen.findByRole('button', { name: 'Novo login' }))
    const form = screen.getByRole('dialog', { name: 'Novo login' })
    await userEvent.type(within(form).getByLabelText(/^Login/), 'Joana')
    await userEvent.type(within(form).getByLabelText('Nome'), 'Joana')
    await userEvent.selectOptions(within(form).getByLabelText('Cargo'), 'Triagem')
    await userEvent.click(within(form).getByRole('button', { name: 'Criar login' }))

    expect(await screen.findByLabelText('Senha temporária')).toHaveTextContent('k7mq-x4hp-9tdw')
    expect(pedidos.find((p) => p.metodo === 'POST')!.corpo).toMatchObject({ login: 'joana', nome: 'Joana', cargo: 'Triagem' })
    await userEvent.click(screen.getByRole('button', { name: 'Já anotei' }))
    expect(screen.queryByText('k7mq-x4hp-9tdw')).not.toBeInTheDocument()
  })

  it('mostra os erros do servidor no formulário', async () => {
    servidorFalso({
      'GET /api/admin/usuarios': () => ({ corpo: CONTAS }),
      'POST /api/admin/usuarios': () => ({ status: 422, corpo: { erros: ['Já existe o login diego.', 'Informe o nome.'] } }),
    })
    render(<TelaAdmin usuario={RAFAEL} aoSair={() => {}} />)
    await userEvent.click(await screen.findByRole('button', { name: 'Novo login' }))
    await userEvent.click(screen.getByRole('button', { name: 'Criar login' }))
    const erros = await screen.findByRole('alert')
    expect(erros).toHaveTextContent('Já existe o login diego.')
    expect(erros).toHaveTextContent('Informe o nome.')
  })

  it('desativar pede confirmação antes de mandar ao servidor', async () => {
    const { pedidos } = servidorFalso({
      'GET /api/admin/usuarios': () => ({ corpo: CONTAS }),
      'POST /api/admin/usuarios/diego/desativar': () => ({ corpo: { ...CONTAS[0], ativo: false } }),
    })
    render(<TelaAdmin usuario={RAFAEL} aoSair={() => {}} />)
    const linha = (await screen.findByText('diego')).closest('tr')!
    await userEvent.click(within(linha).getByRole('button', { name: 'Desativar' }))
    expect(pedidos.some((p) => p.url.endsWith('/desativar'))).toBe(false)
    await userEvent.click(within(linha).getByRole('button', { name: 'Sim, desativar' }))
    expect(await screen.findByRole('status')).toHaveTextContent('Diego foi desativado(a).')
    expect(pedidos.some((p) => p.url === '/api/admin/usuarios/diego/desativar' && p.metodo === 'POST')).toBe(true)
  })

  it('redefinir senha mostra a temporária nova', async () => {
    servidorFalso({
      'GET /api/admin/usuarios': () => ({ corpo: CONTAS }),
      'POST /api/admin/usuarios/diego/senha': () => ({ corpo: { conta: { ...CONTAS[0], senhaTemporaria: true }, senhaTemporaria: 'abcd-efgh-jkmn' } }),
    })
    render(<TelaAdmin usuario={RAFAEL} aoSair={() => {}} />)
    const linha = (await screen.findByText('diego')).closest('tr')!
    await userEvent.click(within(linha).getByRole('button', { name: 'Redefinir senha' }))
    expect(await screen.findByLabelText('Senha temporária')).toHaveTextContent('abcd-efgh-jkmn')
  })
})

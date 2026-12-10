import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Maquina } from '../api/inventario'
import { SAUDE_OK, servidorFalso } from '../teste/servidorFalso'
import { FormSoftware } from './FormSoftware'

afterEach(() => vi.unstubAllGlobals())

describe('adicionar software', () => {
  it('comercial: manda nome, licença, tipo e a chave; limpa e mantém a categoria', async () => {
    const maquina = { nSemin: 'IC21' } as Maquina
    const { pedidos } = servidorFalso({ ...SAUDE_OK, 'POST /api/inventario/IC21/softwares': () => ({ status: 201, corpo: maquina }) })
    const aoAdicionar = vi.fn()
    render(<FormSoftware nSemin="IC21" autoria={{ chave: 'k1', usuario: 'Magno' }} aoAdicionar={aoAdicionar} />)
    const form = screen.getByRole('form', { name: 'Adicionar software' })

    await userEvent.type(within(form).getByLabelText('Nome *'), '7-Zip')
    await userEvent.selectOptions(within(form).getByLabelText('Tipo'), 'Gratuito')
    await userEvent.click(within(form).getByRole('button', { name: 'Adicionar' }))

    expect(aoAdicionar).toHaveBeenCalledWith(maquina, '7-Zip adicionado em IC21.')
    const envio = pedidos.find((p) => p.metodo === 'POST')!
    expect(envio.corpo).toEqual({ categoria: 'comercial', nome: '7-Zip', licenca: '', tipo: 'Gratuito', linguagem: '' })
    expect(envio.cabecalhos['x-chave-edicao']).toBe('k1')
    expect(envio.cabecalhos['x-usuario']).toBe('Magno')
    expect(within(form).getByLabelText('Nome *')).toHaveValue('')
  })

  it('PMSL troca licença e tipo por linguagem; erros do servidor aparecem', async () => {
    servidorFalso({ ...SAUDE_OK, 'POST /api/inventario/IC21/softwares': () => ({ status: 422, corpo: { erros: ['Helplixo já está cadastrado nesta máquina.'] } }) })
    render(<FormSoftware nSemin="IC21" autoria={{ chave: 'k1', usuario: 'Magno' }} aoAdicionar={vi.fn()} />)
    const form = screen.getByRole('form', { name: 'Adicionar software' })

    await userEvent.selectOptions(within(form).getByLabelText('Categoria'), 'pmsl')
    expect(within(form).queryByLabelText('Licença')).not.toBeInTheDocument()
    expect(within(form).getByLabelText('Linguagem')).toBeInTheDocument()
    await userEvent.type(within(form).getByLabelText('Nome *'), 'Helplixo')
    await userEvent.click(within(form).getByRole('button', { name: 'Adicionar' }))
    expect(await within(form).findByRole('alert')).toHaveTextContent('Helplixo já está cadastrado nesta máquina.')
  })
})

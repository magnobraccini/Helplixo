import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Chamado } from '../api/chamados'
import { perfilDoEndereco } from '../secoes'
import { SAUDE_OK, servidorFalso } from '../teste/servidorFalso'
import { FILTRO_INICIAL } from './estado'
import { TelaChamados } from './TelaChamados'

const hoje = new Date().toISOString().slice(0, 10)
const chamado = (p: Partial<Chamado>): Chamado => ({
  numero: '1', nSemin: null, setor: 'Protocolo - SEAD', contato: 'Ana', email: null, problema: 'Impressora', descricao: 'x', observacao: null,
  tecnico: 'Diego', area: 'Sup. Técnico', status: 'Aberto', urgencia: 'Normal', ocorrencia: 'Defeito', naoComputavel: false,
  abertoEm: `${hoje}T08:00:00`, andamento: [], fechamento: null, ...p,
})
const ABERTO = chamado({ numero: '177457' })
const FECHADO = chamado({ numero: '177436', status: 'Fechado', tecnico: 'Magno' })

afterEach(() => vi.unstubAllGlobals())

function tela(cargo: string, aberto: string | null = null) {
  const avisar = vi.fn()
  render(
    <TelaChamados
      aberto={aberto}
      aba="dados"
      aoAbrir={vi.fn()}
      aoVoltar={vi.fn()}
      aoAbrirMaquina={vi.fn()}
      aoVisitarChamado={vi.fn()}
      filtro={{ ...FILTRO_INICIAL, status: 'Todos' }}
      aoMudarFiltro={vi.fn()}
      avisar={avisar}
      tecnicos={['Magno', 'Diego', 'Rafael']}
      agora={Date.now()}
      quem={{ usuario: cargo === 'Técnico' ? 'Magno' : 'Lúcia', cargo }}
    />,
  )
  return avisar
}

describe('trocar técnico na lista', () => {
  it('o Técnico troca na própria linha; fechados ficam como texto', async () => {
    const { pedidos } = servidorFalso({
      ...SAUDE_OK,
      'GET /api/chamados': () => ({ corpo: [ABERTO, FECHADO] }),
      'PUT /api/chamados/177457/tecnico': () => ({ corpo: { ...ABERTO, tecnico: 'Rafael' } }),
    })
    const avisar = tela('Técnico')
    const escolha = await screen.findByRole('combobox', { name: 'Técnico do chamado 177457' })
    expect(escolha).toHaveValue('Diego')
    expect(screen.queryByRole('combobox', { name: 'Técnico do chamado 177436' })).not.toBeInTheDocument()

    await userEvent.selectOptions(escolha, 'Rafael')
    expect(avisar).toHaveBeenCalledWith('Chamado 177457 agora está com Rafael.')
    expect(screen.getByRole('combobox', { name: 'Técnico do chamado 177457' })).toHaveValue('Rafael')
    const envio = pedidos.find((p) => p.metodo === 'PUT')!
    expect(envio.corpo).toEqual({ tecnico: 'Rafael' })
    expect(envio.cabecalhos['x-cargo']).toBe('Técnico')
  })

  it('a Triagem só lê o técnico', async () => {
    servidorFalso({ ...SAUDE_OK, 'GET /api/chamados': () => ({ corpo: [ABERTO] }) })
    tela('Triagem')
    await screen.findByText('177457')
    expect(screen.queryByRole('combobox', { name: /Técnico do chamado/ })).not.toBeInTheDocument()
  })
})

describe('assumir chamado', () => {
  it('o Técnico assume um chamado aberto pela ficha', async () => {
    servidorFalso({
      ...SAUDE_OK,
      'GET /api/chamados': () => ({ corpo: [ABERTO] }),
      'GET /api/chamados/177457': () => ({ corpo: ABERTO }),
      'POST /api/chamados/177457/assumir': () => ({ corpo: { ...ABERTO, status: 'Em andamento', tecnico: 'Magno' } }),
    })
    const avisar = tela('Técnico', '177457')
    await userEvent.click(await screen.findByRole('button', { name: 'Assumir chamado' }))

    expect(avisar).toHaveBeenCalledWith('Você assumiu o chamado 177457. Status: em andamento.')
    // Em andamento: o botão some.
    expect(screen.queryByRole('button', { name: 'Assumir chamado' })).not.toBeInTheDocument()
    expect(screen.getAllByText('Em andamento').length).toBeGreaterThan(0)
  })

  it('a Triagem não vê o botão de assumir', async () => {
    servidorFalso({ ...SAUDE_OK, 'GET /api/chamados': () => ({ corpo: [ABERTO] }), 'GET /api/chamados/177457': () => ({ corpo: ABERTO }) })
    tela('Triagem', '177457')
    await screen.findByRole('button', { name: 'Gerar PDF' })
    expect(screen.queryByRole('button', { name: 'Assumir chamado' })).not.toBeInTheDocument()
  })

  it('se o servidor recusar, avisa o motivo', async () => {
    servidorFalso({
      ...SAUDE_OK,
      'GET /api/chamados': () => ({ corpo: [ABERTO] }),
      'GET /api/chamados/177457': () => ({ corpo: ABERTO }),
      'POST /api/chamados/177457/assumir': () => ({ status: 422, corpo: { erros: ['Só dá para assumir um chamado Aberto.'] } }),
    })
    const avisar = tela('Chefe de TI', '177457')
    await userEvent.click(await screen.findByRole('button', { name: 'Assumir chamado' }))
    expect(avisar).toHaveBeenCalledWith('Só dá para assumir um chamado Aberto.')
  })
})

describe('perfil pelo endereço (até existir o login)', () => {
  it('aceita os 3 perfis e cai na Triagem no resto', () => {
    expect(perfilDoEndereco('?perfil=T%C3%A9cnico')).toBe('Técnico')
    expect(perfilDoEndereco('?perfil=Chefe%20de%20TI')).toBe('Chefe de TI')
    expect(perfilDoEndereco('?perfil=Prefeito')).toBe('Triagem')
    expect(perfilDoEndereco('')).toBe('Triagem')
  })
})


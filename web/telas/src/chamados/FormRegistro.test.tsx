import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Chamado } from '../api/chamados'
import { SAUDE_OK, servidorFalso } from '../teste/servidorFalso'
import { FormRegistro } from './FormRegistro'
import { TelaChamados } from './TelaChamados'
import { FILTRO_INICIAL } from './estado'

const OPCOES = {
  proximoNumero: '177458',
  opcoes: {
    setores: ['Protocolo - SEAD', 'Tributação - SEFAZ'],
    problemas: ['Hardware', 'Impressora'],
    areas: ['Sup. Técnico', 'Redes'],
    urgencias: ['Baixa', 'Normal', 'Alta'],
    ocorrencias: ['Solicitação', 'Defeito'],
  },
}
const NB02 = { nSemin: 'NB02', patrimonio: '1', tipo: 'Notebook', modelo: 'Dell 3520', local: 'Protocolo - SEAD', usuario: 'Carla Mendes', situacao: 'Em uso', office: '' }

const rotas = (extra = {}) => ({
  ...SAUDE_OK,
  'GET /api/chamados/opcoes': () => ({ corpo: OPCOES }),
  'GET /api/contatos/internos': () => ({
    corpo: { contatos: [{ nome: 'Carla Mendes', setor: 'Protocolo - SEAD', andar: null, ramal: '2001', email: 'carla@exemplo.gov.br' }], total: 1, deTotal: 1, opcoes: { secretarias: [], andares: [] } },
  }),
  'GET /api/inventario': () => ({ corpo: { maquinas: [NB02], total: 1, temMais: false } }),
  ...extra,
})

afterEach(() => vi.unstubAllGlobals())

function abrirForm(cargo = 'Triagem', aoRegistrar = vi.fn()) {
  render(
    <FormRegistro
      quem={{ usuario: 'Lúcia', cargo }}
      podeEscolherTecnico={cargo === 'Chefe de TI'}
      tecnicos={['Magno', 'Diego']}
      agora={new Date(2026, 10, 26, 10, 5).getTime()}
      aoRegistrar={aoRegistrar}
      aoCancelar={vi.fn()}
    />,
  )
  return screen.getByRole('form', { name: 'Registrar chamado' })
}

describe('registrar chamado', () => {
  it('mostra o próximo número, completa setor e contato pela máquina e envia quem registra', async () => {
    const criado = { numero: '177458', contato: 'Carla Mendes', setor: 'Protocolo - SEAD', nSemin: 'NB02' } as Chamado
    const { pedidos } = servidorFalso(rotas({ 'POST /api/chamados': () => ({ status: 201, corpo: criado }) }))
    const aoRegistrar = vi.fn()
    const form = abrirForm('Triagem', aoRegistrar)

    expect(await within(form).findByText('177458')).toBeInTheDocument()
    expect(within(form).getByText('26/11/2026')).toBeInTheDocument()
    // A Triagem não escolhe técnico.
    expect(within(form).queryByLabelText('Técnico')).not.toBeInTheDocument()

    await userEvent.type(within(form).getByLabelText(/Nº Semin/), 'nb02')
    expect(await within(form).findByText('✓ Notebook Dell 3520 · Protocolo - SEAD')).toBeInTheDocument()
    expect(within(form).getByLabelText(/^Setor - Secretaria/)).toHaveValue('Protocolo - SEAD')
    expect(within(form).getByLabelText('Contato(s) *')).toHaveValue('Carla Mendes')
    expect(within(form).getByLabelText('E-mail do contato')).toHaveValue('carla@exemplo.gov.br')

    await userEvent.selectOptions(within(form).getByLabelText('Problema *'), 'Hardware')
    await userEvent.type(within(form).getByLabelText('Descrição *'), 'Não liga.')
    await userEvent.click(within(form).getByRole('button', { name: 'Registrar' }))

    expect(aoRegistrar).toHaveBeenCalledWith(criado)
    const envio = pedidos.find((p) => p.metodo === 'POST')!
    expect(envio.corpo).toMatchObject({ nSemin: 'NB02', semMaquina: false, setor: 'Protocolo - SEAD', problema: 'Hardware', urgencia: 'Normal', tecnico: '' })
    expect(envio.cabecalhos['x-cargo']).toBe('Triagem')
    expect(envio.cabecalhos['x-usuario']).toBe('Lúcia')
  })

  it('código incompleto mostra sugestões; "Sem máquina" desliga o campo', async () => {
    servidorFalso(rotas())
    const form = abrirForm()
    await userEvent.type(within(form).getByLabelText(/Nº Semin/), 'nb')
    const lista = await within(form).findByRole('listbox', { name: 'Máquinas encontradas' })
    await userEvent.click(within(lista).getByRole('option', { name: /NB02/ }))
    expect(within(form).getByLabelText(/Nº Semin/)).toHaveValue('NB02')

    await userEvent.click(within(form).getByLabelText(/Sem máquina/))
    expect(within(form).getByLabelText(/Nº Semin/)).toBeDisabled()
    expect(within(form).getByText('Chamado sem máquina: escolha ou digite o setor.')).toBeInTheDocument()
  })

  it('sem máquina, o setor pode ser digitado à mão', async () => {
    servidorFalso(rotas())
    const form = abrirForm()
    await within(form).findByText('177458')
    await userEvent.click(within(form).getByLabelText(/Sem máquina/))
    const setor = within(form).getByLabelText(/^Setor - Secretaria/)
    await userEvent.type(setor, 'Almoxarifado - SEAD')
    expect(setor).toHaveValue('Almoxarifado - SEAD')
  })

  it('o Chefe de TI escolhe o técnico; os erros do servidor aparecem na lista', async () => {
    servidorFalso(rotas({ 'POST /api/chamados': () => ({ status: 422, corpo: { erros: ['Escolha o problema.', 'Escreva a descrição do pedido.'] } }) }))
    const form = abrirForm('Chefe de TI')
    await within(form).findByText('177458')
    expect(within(form).getByLabelText('Técnico')).toHaveValue('')

    await userEvent.click(within(form).getByRole('button', { name: 'Registrar' }))
    const alerta = await within(form).findByRole('alert')
    expect(alerta).toHaveTextContent('• Escolha o problema.')
    expect(alerta).toHaveTextContent('• Escreva a descrição do pedido.')
  })
})

describe('registrar chamado na lista', () => {
  const tela = (cargo: string) => {
    const aoMudarFiltro = vi.fn()
    const avisar = vi.fn()
    render(
      <TelaChamados
        aberto={null}
        aba="dados"
        aoAbrir={vi.fn()}
        aoVoltar={vi.fn()}
        aoAbrirMaquina={vi.fn()}
        aoVisitarChamado={vi.fn()}
        filtro={{ ...FILTRO_INICIAL, status: 'Todos' }}
        aoMudarFiltro={aoMudarFiltro}
        avisar={avisar}
        tecnicos={['Magno']}
        agora={Date.now()}
        quem={{ usuario: 'X', cargo }}
      />,
    )
    return { aoMudarFiltro, avisar }
  }

  it('o Técnico não vê o botão e lê por quê', () => {
    servidorFalso(rotas({ 'GET /api/chamados': () => ({ corpo: [] }) }))
    tela('Técnico')
    expect(screen.queryByRole('button', { name: 'Registrar chamado' })).not.toBeInTheDocument()
    expect(screen.getByRole('note')).toHaveTextContent('registrados pela triagem e pelos chefes de TI')
  })

  it('a Triagem abre o formulário; ao registrar, fecha, volta para Abertos e avisa', async () => {
    const criado = { numero: '177458', contato: 'Carla Mendes', setor: 'Protocolo - SEAD', nSemin: null } as Chamado
    servidorFalso(rotas({ 'GET /api/chamados': () => ({ corpo: [] }), 'POST /api/chamados': () => ({ status: 201, corpo: criado }) }))
    const { aoMudarFiltro, avisar } = tela('Triagem')
    await userEvent.click(screen.getByRole('button', { name: 'Registrar chamado' }))
    const form = screen.getByRole('form', { name: 'Registrar chamado' })
    await within(form).findByText('177458')
    await userEvent.click(within(form).getByRole('button', { name: 'Registrar' }))

    expect(avisar).toHaveBeenCalledWith('Chamado 177458 registrado para Carla Mendes (Protocolo - SEAD), sem máquina.')
    expect(aoMudarFiltro).toHaveBeenCalledWith(expect.objectContaining({ status: 'Aberto' }))
    expect(screen.queryByRole('form', { name: 'Registrar chamado' })).not.toBeInTheDocument()
  })
})

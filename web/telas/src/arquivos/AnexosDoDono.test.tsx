import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Arquivo } from '../api/arquivos'
import { SAUDE_OK, servidorFalso } from '../teste/servidorFalso'
import { AnexosDoDono } from './AnexosDoDono'

afterEach(() => vi.unstubAllGlobals())

const URL_CHAMADO = '/api/chamados/177457/arquivos'
const PRINT: Arquivo = {
  id: 'a1',
  dono: 'chamado',
  donoId: '177457',
  nome: 'erro na tela.png',
  categoria: 'imagem',
  tamanho: 1_572_864,
  quem: 'Lúcia',
  em: '2026-12-09T10:30:00',
}
const QUEM = { 'X-Usuario': 'Diego', 'X-Cargo': 'Técnico' }

function abrir(podeEnviar = true, podeApagar = () => true) {
  return render(
    <AnexosDoDono
      dono={{ tipo: 'chamado', numero: '177457' }}
      podeEnviar={podeEnviar}
      motivoSemEnvio="O chamado está fechado: só o Chefe de TI anexa arquivos nele."
      podeApagar={podeApagar}
      cabecalhos={QUEM}
    />,
  )
}

describe('anexos do chamado', () => {
  it('lista os arquivos com tamanho, quem enviou e quando, e o link baixa do servidor', async () => {
    servidorFalso({ ...SAUDE_OK, [`GET ${URL_CHAMADO}`]: () => ({ corpo: [PRINT] }) })
    abrir()
    const link = await screen.findByRole('link', { name: 'erro na tela.png' })
    expect(link).toHaveAttribute('href', `${URL_CHAMADO}/a1`)
    expect(screen.getByText('1,5 MB · Lúcia · 09/12 às 10:30')).toBeInTheDocument()
  })

  it('envia o arquivo com quem faz e mostra na lista', async () => {
    const { pedidos } = servidorFalso({
      ...SAUDE_OK,
      [`GET ${URL_CHAMADO}`]: () => ({ corpo: [] }),
      [`POST ${URL_CHAMADO}`]: () => ({ status: 201, corpo: { ...PRINT, id: 'a2', nome: 'log.txt', categoria: 'documento', tamanho: 2048, quem: 'Diego' } }),
    })
    abrir()
    expect(await screen.findByText('Nenhum arquivo anexado.')).toBeInTheDocument()
    await userEvent.upload(screen.getByLabelText('+ Anexar arquivo'), new File(['linha 1'], 'log.txt', { type: 'text/plain' }))

    expect(await screen.findByRole('link', { name: 'log.txt' })).toBeInTheDocument()
    const envio = pedidos.find((p) => p.metodo === 'POST')!
    expect(envio.cabecalhos['x-usuario']).toBe('Diego')
    expect(envio.cabecalhos['x-cargo']).toBe('Técnico')
  })

  it('mostra a recusa do servidor', async () => {
    servidorFalso({
      ...SAUDE_OK,
      [`GET ${URL_CHAMADO}`]: () => ({ corpo: [] }),
      [`POST ${URL_CHAMADO}`]: () => ({ status: 422, corpo: { erros: ['Programas (.exe) só podem ser anexados dentro de um .zip.'] } }),
    })
    abrir()
    await screen.findByText('Nenhum arquivo anexado.')
    await userEvent.upload(screen.getByLabelText('+ Anexar arquivo'), new File(['MZ'], 'driver.exe'))
    expect(await screen.findByRole('alert')).toHaveTextContent('Programas (.exe) só podem ser anexados dentro de um .zip.')
  })

  it('sem permissão para enviar, mostra o motivo no lugar do botão', async () => {
    servidorFalso({ ...SAUDE_OK, [`GET ${URL_CHAMADO}`]: () => ({ corpo: [PRINT] }) })
    abrir(false, () => false)
    await screen.findByRole('link', { name: 'erro na tela.png' })
    expect(screen.queryByLabelText('+ Anexar arquivo')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Apagar/ })).not.toBeInTheDocument()
    expect(screen.getByText('O chamado está fechado: só o Chefe de TI anexa arquivos nele.')).toBeInTheDocument()
  })

  it('apagar pede confirmação e tira o arquivo da lista', async () => {
    const { pedidos } = servidorFalso({
      ...SAUDE_OK,
      [`GET ${URL_CHAMADO}`]: () => ({ corpo: [PRINT] }),
      [`DELETE ${URL_CHAMADO}/a1`]: () => ({ status: 204 }),
    })
    abrir()
    await userEvent.click(await screen.findByRole('button', { name: 'Apagar erro na tela.png' }))
    const item = screen.getByText('Apagar de vez?')
    await userEvent.click(within(item).getByRole('button', { name: 'Sim, apagar' }))

    expect(await screen.findByText('Nenhum arquivo anexado.')).toBeInTheDocument()
    expect(pedidos.some((p) => p.metodo === 'DELETE' && p.cabecalhos['x-usuario'] === 'Diego')).toBe(true)
  })
})

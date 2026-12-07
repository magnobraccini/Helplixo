import { render } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { CenaInicio } from './CenaInicio'
import { PALETAS_CAPA } from './capaPaletas'

const desenhar = (fundo: 'escritorio' | 'perifericos', noite = false) =>
  render(
    <svg>
      <CenaInicio t={PALETAS_CAPA.papel} noite={noite} fundo={fundo} />
    </svg>,
  ).container

describe('capa do Início', () => {
  it('o Zenas aparece trabalhando nos dois fundos, com o chamado na tela do monitor', () => {
    for (const fundo of ['escritorio', 'perifericos'] as const) {
      const svg = desenhar(fundo)
      expect(svg.textContent).toContain('Zenas')
      expect(svg.textContent).toContain('#1045')
    }
  })

  it('escritório tem a janela; periféricos tem as teclas Ctrl Alt Del', () => {
    expect(desenhar('escritorio').querySelector('#capa-janela')).not.toBeNull()
    expect(desenhar('escritorio').textContent).not.toContain('Ctrl')
    expect(desenhar('perifericos').textContent).toContain('CtrlAltDel')
  })

  it('o sol vira lua à noite (a lua não tem raios)', () => {
    const raiosDia = desenhar('perifericos', false).querySelectorAll('circle[r="22"]').length
    const raiosNoite = desenhar('perifericos', true).querySelectorAll('circle[r="22"]').length
    expect(raiosDia).toBeGreaterThan(raiosNoite)
  })
})

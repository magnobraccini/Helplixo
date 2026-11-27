import { useEffect, useState } from 'react'
import { createPortal } from 'react-dom'
import type { Chamado } from '../api/chamados'
import { buscarFichaMaquina } from '../api/inventario'
import { folhaDoChamado } from './documentos'

type Props = { chamados: Chamado[]; aoFechar: () => void }

/**
 * Mostra as folhas como vão sair. "Baixar PDF" abre a impressão do navegador:
 * lá, escolha "Salvar como PDF". Na impressão só as folhas aparecem (veja chamados.css).
 */
export function VisualizarPdf({ chamados, aoFechar }: Props) {
  const [equipamentos, setEquipamentos] = useState<Record<string, string>>({})

  useEffect(() => {
    const aoTeclar = (e: KeyboardEvent) => e.key === 'Escape' && aoFechar()
    document.addEventListener('keydown', aoTeclar)
    return () => document.removeEventListener('keydown', aoTeclar)
  }, [aoFechar])

  // O "Equipamento" vem do Inventário; se ele não responder, a folha mostra "—".
  useEffect(() => {
    let ativo = true
    const semins = [...new Set(chamados.map((c) => c.nSemin).filter((s): s is string => !!s))]
    for (const s of semins) {
      buscarFichaMaquina(s)
        .then((f) => ativo && setEquipamentos((e) => ({ ...e, [s]: `${f.maquina.tipo} ${f.maquina.modelo}` })))
        .catch(() => {})
    }
    return () => {
      ativo = false
    }
  }, [chamados])

  const titulo = chamados.length === 1 ? `PDF do chamado ${chamados[0].numero}` : `PDF de ${chamados.length} chamados`

  // Direto no <body>: assim a impressão consegue esconder todo o resto da página.
  return createPortal(
    <div className="fundo-pdf" role="dialog" aria-modal="true" aria-label={titulo}>
      <div className="pdf-barra">
        <b>{titulo}</b>
        <button type="button" className="botao botao-principal" onClick={() => window.print()}>
          Baixar PDF
        </button>
        <button type="button" className="botao pdf-fechar" onClick={aoFechar}>
          Fechar
        </button>
      </div>
      <p className="pdf-dica">Na janela de impressão, escolha “Salvar como PDF” como impressora.</p>
      <div className="pdf-folhas">
        {chamados.map((c) => {
          const f = folhaDoChamado(c, c.nSemin ? equipamentos[c.nSemin] : undefined)
          return (
            <article key={c.numero} className="pdf-folha" aria-label={`Folha do chamado ${c.numero}`}>
              <div className="pdf-cabecalho">
                <span>
                  <b>Prefeitura Municipal · Informática</b>
                  <span>Ficha de chamado</span>
                </span>
                <span className="pdf-cabecalho-direita">
                  <b>Nº {f.numero}</b>
                  <span>{f.dataHora}</span>
                </span>
              </div>
              <table>
                <tbody>
                  {f.linhas.map((l) => (
                    <tr key={l.k}>
                      <td>{l.k}</td>
                      <td>{l.v}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
              <p className="pdf-titulo">Descrição</p>
              <p className="pdf-texto">{f.descricao}</p>
              <p className="pdf-titulo">Resultado</p>
              <p className="pdf-texto">{f.resultado}</p>
              <div className="pdf-assinaturas">
                <span>Técnico</span>
                <span>Contato</span>
              </div>
            </article>
          )
        })}
      </div>
    </div>,
    document.body,
  )
}

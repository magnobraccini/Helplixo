import { CabecalhoPagina } from '../leiaute/CabecalhoPagina'
import { FERRAMENTAS, type Ferramenta } from './lista'
import './ferramentas.css'

type Props = { avisar: (mensagem: string) => void; ferramentas?: Ferramenta[] }

/** Comandos do dia a dia para copiar (maquete, linhas 1699 a 1715). O navegador não pode abrir programas no PC. */
export function TelaFerramentas({ avisar, ferramentas = FERRAMENTAS }: Props) {
  const copiar = async (f: Ferramenta) => {
    try {
      await navigator.clipboard.writeText(f.comando)
      avisar(`Comando copiado: ${f.comando}`)
    } catch {
      avisar('Não foi possível copiar. Selecione o comando e use Ctrl C.')
    }
  }

  return (
    <>
      <CabecalhoPagina titulo="Ferramentas" subtitulo="Comandos e programas do dia a dia." />
      <div role="note" className="nota-ferramentas">
        <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true">
          <circle cx="12" cy="12" r="9" />
          <path d="M12 8h.01M11 12h1v5h1" />
        </svg>
        <span>No navegador, a ferramenta mostra o comando para copiar. Abrir o programa direto exigiria um pequeno “ajudante” instalado no PC.</span>
      </div>
      <ul className="lista-ferramentas" aria-label="Ferramentas">
        {ferramentas.map((f) => (
          <li key={f.nome} className="ferramenta">
            <div className="ferramenta-textos">
              <span className="ferramenta-nome">{f.nome}</span>
              <span className="ferramenta-descricao">{f.descricao}</span>
              <code className="ferramenta-comando">{f.comando}</code>
            </div>
            <button type="button" className="botao ferramenta-copiar" aria-label={`Copiar o comando de ${f.nome}`} onClick={() => void copiar(f)}>
              Copiar
            </button>
          </li>
        ))}
      </ul>
    </>
  )
}

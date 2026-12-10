import { useEffect, useState } from 'react'
import { processosParecidos, type Parecido } from '../api/processos'

// "Processos parecidos" na ficha do chamado (maquete, linhas 858 a 870).
// A comparação é feita no servidor: palavras em comum (mínimo 2) entre o chamado e o título e a pasta do processo.

type Props = { texto: string; aoAbrirProcesso: (id: string) => void }
type Carga = { texto: string; lista: Parecido[]; erro: boolean }

export function ProcessosParecidos({ texto, aoAbrirProcesso }: Props) {
  const [carga, setCarga] = useState<Carga>({ texto: '', lista: [], erro: false })

  useEffect(() => {
    let ativo = true
    processosParecidos(texto)
      .then((lista) => ativo && setCarga({ texto, lista, erro: false }))
      .catch(() => ativo && setCarga({ texto, lista: [], erro: true }))
    return () => {
      ativo = false
    }
  }, [texto])

  const pronto = carga.texto === texto
  return (
    <aside className="parecidos" aria-labelledby="parecidos-titulo">
      <h2 id="parecidos-titulo">Processos parecidos</h2>
      <span className="nota-campo">Procurados pelas palavras do problema e da descrição.</span>
      {!pronto && <span className="nota-campo">Procurando…</span>}
      {pronto && carga.erro && <span className="nota-campo">Não foi possível procurar agora.</span>}
      {pronto &&
        carga.lista.map((p) => (
          <button key={p.id} type="button" className="parecido" onClick={() => aoAbrirProcesso(p.id)}>
            <span className="parecido-titulo">{p.titulo}</span>
            <span className="parecido-dica">
              {p.caminho || 'Sem pasta'} · Palavras em comum: {p.palavras.join(', ')}
            </span>
          </button>
        ))}
      {pronto && !carga.erro && carga.lista.length === 0 && <span className="nota-campo">Nenhum processo parecido ainda.</span>}
    </aside>
  )
}

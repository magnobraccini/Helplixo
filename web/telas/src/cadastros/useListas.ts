import { useEffect, useState } from 'react'
import { listarCadastros, type Listas } from '../api/cadastros'

const VAZIAS: Listas = { setores: [], problemas: [], areas: [], ocorrencias: [], locais: [] }

/** As listas mestres ativas, pedidas ao servidor quando o formulário abre (o Admin pode ter mudado). */
export function useListas(): Listas {
  const [listas, setListas] = useState<Listas>(VAZIAS)
  useEffect(() => {
    let ativo = true
    listarCadastros()
      .then((l) => ativo && setListas(l))
      .catch(() => {})
    return () => {
      ativo = false
    }
  }, [])
  return listas
}

/**
 * As opções de um campo de escolha. Se o valor atual não está na lista (um setor desativado, um local antigo,
 * um setor digitado à mão), ele continua como opção: abrir e salvar uma ficha antiga não apaga o que ela tinha.
 */
export const comAtual = (lista: string[], atual: string) => (atual && !lista.includes(atual) ? [atual, ...lista] : lista)

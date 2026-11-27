import { useState, type FormEvent } from 'react'
import { ErroDaApi } from '../api/cliente'
import { adicionarSoftware, TIPOS_LICENCA, type Autoria, type Maquina, type PedidoSoftware } from '../api/inventario'

// "Adicionar software" da aba Softwares instalados, no modo edição (maquete, linhas 1175 a 1193 e adicionarSoft).

type Props = { nSemin: string; autoria: Autoria; aoAdicionar: (m: Maquina, mensagem: string) => void }

const VAZIO: PedidoSoftware = { categoria: 'comercial', nome: '', licenca: '', tipo: 'OEM', linguagem: '' }

export function FormSoftware({ nSemin, autoria, aoAdicionar }: Props) {
  const [f, setF] = useState<PedidoSoftware>(VAZIO)
  const [erros, setErros] = useState<string[]>([])
  const [enviando, setEnviando] = useState(false)
  const mudar = (parcial: Partial<PedidoSoftware>) => {
    setErros([])
    setF((x) => ({ ...x, ...parcial }))
  }
  const pmsl = f.categoria === 'pmsl'

  const enviar = async (e: FormEvent) => {
    e.preventDefault()
    setEnviando(true)
    try {
      const m = await adicionarSoftware(nSemin, f, autoria)
      // Limpa o formulário, mas mantém a categoria (para cadastrar vários seguidos).
      setF({ ...VAZIO, categoria: f.categoria })
      aoAdicionar(m, `${f.nome.trim()} adicionado em ${nSemin}.`)
    } catch (falha) {
      setErros(falha instanceof ErroDaApi ? falha.erros : ['Não foi possível falar com o servidor. Confira se ele está no ar e tente de novo.'])
    } finally {
      setEnviando(false)
    }
  }

  return (
    <form className="painel-form form-software" onSubmit={enviar} aria-label="Adicionar software" noValidate>
      <div className="grade-campos grade-campos-fim">
        <label className="campo">
          Categoria
          <select value={f.categoria} onChange={(e) => mudar({ categoria: e.target.value as PedidoSoftware['categoria'] })}>
            <option value="comercial">Software comercial</option>
            <option value="pmsl">Software PMSL</option>
          </select>
        </label>
        <label className="campo">
          Nome *
          <input type="text" value={f.nome} onChange={(e) => mudar({ nome: e.target.value })} placeholder="Ex.: Microsoft Office 2019 Standard" />
        </label>
        {pmsl ? (
          <label className="campo">
            Linguagem
            <input type="text" value={f.linguagem} onChange={(e) => mudar({ linguagem: e.target.value })} placeholder="Ex.: Delphi" />
          </label>
        ) : (
          <>
            <label className="campo">
              Licença
              <input type="text" value={f.licenca} onChange={(e) => mudar({ licenca: e.target.value })} placeholder="Vazio = sem licença" />
            </label>
            <label className="campo">
              Tipo
              <select value={f.tipo} onChange={(e) => mudar({ tipo: e.target.value })}>
                {TIPOS_LICENCA.map((t) => (
                  <option key={t} value={t}>
                    {t}
                  </option>
                ))}
              </select>
            </label>
          </>
        )}
        <button type="submit" className="botao botao-principal" disabled={enviando}>
          Adicionar
        </button>
      </div>
      {erros.length > 0 && (
        <div role="alert" className="caixa-erro lista-erros">
          {erros.map((er) => (
            <span key={er}>• {er}</span>
          ))}
        </div>
      )}
    </form>
  )
}

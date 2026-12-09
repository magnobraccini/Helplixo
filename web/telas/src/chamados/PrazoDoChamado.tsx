import { useState } from 'react'
import { pausarPrazo, retomarPrazo, type Chamado, type QuemRegistra } from '../api/chamados'
import { ErroDaApi } from '../api/cliente'
import { fmt, instante } from '../util/datas'
import { rotuloPrazo } from './regras'

type Props = {
  chamado: Chamado
  quem: QuemRegistra
  /** O chamado devolvido pelo servidor, com o andamento e o prazo novos. */
  aoMudar: (c: Chamado, mensagem: string) => void
}

const CHEFE = 'Chefe de TI'

/**
 * O prazo (SLA) na ficha: o rótulo e, para o técnico do chamado ou o Chefe de TI, "Aguardando solicitante" (pausa o relógio,
 * com motivo) e "Retomar prazo". O servidor confere as regras de novo.
 */
export function PrazoDoChamado({ chamado: c, quem, aoMudar }: Props) {
  const [pausando, setPausando] = useState(false)
  const [motivo, setMotivo] = useState('')
  const [erros, setErros] = useState<string[]>([])
  const [enviando, setEnviando] = useState(false)
  const rotulo = rotuloPrazo(c.prazo, c.urgencia)
  if (!c.prazo || !rotulo) return null

  const pausa = c.prazo.pausa
  const dele = !!c.tecnico && c.tecnico.trim().toLowerCase() === quem.usuario.trim().toLowerCase()
  const pode = c.status !== 'Fechado' && (quem.cargo === CHEFE || dele)

  const enviar = async (acao: () => Promise<Chamado>, mensagem: string) => {
    setEnviando(true)
    setErros([])
    try {
      const salvo = await acao()
      setPausando(false)
      setMotivo('')
      aoMudar(salvo, mensagem)
    } catch (falha) {
      setErros(falha instanceof ErroDaApi ? falha.erros : ['Não foi possível falar com o servidor. Tente de novo.'])
    } finally {
      setEnviando(false)
    }
  }

  return (
    <div className="prazo-chamado">
      <span className="prazo-rotulo" style={{ color: rotulo.cor }} title={rotulo.titulo}>
        Prazo: {rotulo.texto}
      </span>
      {pausa && (
        <span className="apagado">
          {' '}
          · Aguardando solicitante desde {fmt(instante(pausa.desde))} ({pausa.quem}): {pausa.motivo}
        </span>
      )}
      {pode && !pausa && !pausando && (
        <button type="button" className="botao-pequeno" onClick={() => setPausando(true)}>
          Aguardando solicitante
        </button>
      )}
      {pode && pausa && (
        <button
          type="button"
          className="botao-pequeno"
          disabled={enviando}
          onClick={() => void enviar(() => retomarPrazo(c.numero, quem), `Prazo do chamado ${c.numero} retomado.`)}
        >
          Retomar prazo
        </button>
      )}
      {pausando && (
        <form
          className="prazo-pausa"
          onSubmit={(e) => {
            e.preventDefault()
            void enviar(() => pausarPrazo(c.numero, motivo, quem), `Prazo do chamado ${c.numero} pausado: aguardando solicitante.`)
          }}
        >
          <input
            aria-label="Motivo da pausa"
            placeholder="Ex.: o usuário vai trazer o equipamento amanhã"
            value={motivo}
            maxLength={200}
            onChange={(e) => setMotivo(e.target.value)}
            autoFocus
          />
          <button type="submit" className="botao-pequeno botao-pequeno-principal" disabled={enviando}>
            Pausar prazo
          </button>
          <button
            type="button"
            className="botao-pequeno"
            onClick={() => {
              setPausando(false)
              setErros([])
            }}
          >
            Cancelar
          </button>
        </form>
      )}
      {erros.length > 0 && (
        <div role="alert" className="lista-erros">
          {erros.map((e) => (
            <span key={e}>• {e}</span>
          ))}
        </div>
      )}
    </div>
  )
}

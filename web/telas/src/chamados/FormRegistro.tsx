import { useEffect, useState, type FormEvent } from 'react'
import { opcoesDoRegistro, registrarChamado, type Chamado, type FormularioRegistro, type PedidoRegistro, type QuemRegistra } from '../api/chamados'
import { ErroDaApi } from '../api/cliente'
import { listarInternos, type Interno } from '../api/contatos'
import { buscarMaquinas, type ItemMaquina } from '../api/inventario'
import { fmtData, isoHora } from '../util/datas'
import '../inventario/inventario.css'

// "Registrar chamado" da maquete (web/docs/maquete-v32.dc.html, linhas 568 a 646 e 2470 a 2506).
// As regras são conferidas no servidor (POST /api/chamados); aqui a tela só ajuda a preencher.

type Props = {
  quem: QuemRegistra
  /** Só o Chefe de TI escolhe o técnico no registro; a Triagem não. */
  podeEscolherTecnico: boolean
  tecnicos: string[]
  agora: number
  aoRegistrar: (c: Chamado) => void
  aoCancelar: () => void
}

const VAZIO: PedidoRegistro = {
  nSemin: '', semMaquina: false, setor: '', contato: '', email: '', problema: '', descricao: '', observacao: '',
  tecnico: '', area: 'Sup. Técnico', urgencia: 'Normal', ocorrencia: 'Solicitação', naoComputavel: false,
}

/** O que a busca do Inventário achou para o Nº Semin digitado. */
type Achado = { q: string; maquinas: ItemMaquina[] }

export function FormRegistro({ quem, podeEscolherTecnico, tecnicos, agora, aoRegistrar, aoCancelar }: Props) {
  const [form, setForm] = useState<PedidoRegistro>(VAZIO)
  const [dados, setDados] = useState<FormularioRegistro | null>(null)
  const [colaboradores, setColaboradores] = useState<Interno[]>([])
  const [achado, setAchado] = useState<Achado>({ q: '', maquinas: [] })
  const [erros, setErros] = useState<string[]>([])
  const [enviando, setEnviando] = useState(false)

  // Ao abrir: o próximo número, as listas e os colaboradores (para completar o contato).
  useEffect(() => {
    let ativo = true
    opcoesDoRegistro()
      .then((d) => ativo && setDados(d))
      .catch(() => ativo && setErros(['Não foi possível carregar o formulário. Confira se o servidor está no ar.']))
    listarInternos({ secretaria: '', andar: '', ordem: 'nome', q: '' })
      .then((l) => ativo && setColaboradores(l.contatos))
      .catch(() => {})
    return () => {
      ativo = false
    }
  }, [])

  // O Nº Semin procura no Inventário, esperando parar de digitar.
  const cod = form.semMaquina ? '' : form.nSemin.trim().toUpperCase()
  useEffect(() => {
    if (cod.length < 2) return
    let ativo = true
    const espera = setTimeout(() => {
      buscarMaquinas(cod)
        .then((b) => ativo && setAchado({ q: cod, maquinas: b.maquinas }))
        .catch(() => {})
    }, 250)
    return () => {
      ativo = false
      clearTimeout(espera)
    }
  }, [cod])

  const atual = achado.q === cod ? achado.maquinas : []
  const exata = atual.find((m) => m.nSemin.toUpperCase() === cod)
  const sugestoes = cod.length >= 2 && !exata ? atual.filter((m) => m.situacao !== 'Baixada').slice(0, 6) : []
  const dica = form.semMaquina
    ? { texto: 'Chamado sem máquina: escolha ou digite o setor.', classe: '' }
    : !cod
      ? { texto: 'Digite o Nº Semin da etiqueta.', classe: '' }
      : exata
        ? exata.situacao === 'Baixada'
          ? { texto: `${exata.nSemin} foi baixada: use outra máquina ou marque “Sem máquina”.`, classe: 'dica-erro' }
          : { texto: `✓ ${exata.tipo} ${exata.modelo} · ${exata.local}`, classe: 'dica-ok' }
        : achado.q === cod && cod.length >= 2
          ? { texto: 'Não encontrada no inventário.', classe: 'dica-erro' }
          : { texto: 'Procurando…', classe: '' }

  const porNome = (nome: string) => colaboradores.find((c) => c.nome.toLowerCase() === nome.trim().toLowerCase())
  const mudar = (parcial: Partial<PedidoRegistro>) => setForm((f) => ({ ...f, ...parcial }))

  // Escolher a máquina traz o setor e o contato (como na maquete), sem apagar o que já foi escrito.
  const escolherMaquina = (m: ItemMaquina) => {
    setForm((f) => {
      const c = m.usuario ? porNome(m.usuario) : undefined
      return {
        ...f,
        nSemin: m.nSemin,
        setor: f.setor || (dados?.opcoes.setores.includes(m.local) ? m.local : ''),
        contato: f.contato || c?.nome || '',
        email: f.email || c?.email || '',
      }
    })
  }
  // Quando a máquina digitada aparece no Inventário, completa uma vez (o código vira "visto").
  const [completada, setCompletada] = useState('')
  if (exata && exata.situacao !== 'Baixada' && completada !== exata.nSemin && dados) {
    setCompletada(exata.nSemin)
    escolherMaquina(exata)
  }

  const mudarContato = (nome: string) => {
    const c = porNome(nome)
    setForm((f) => ({ ...f, contato: nome, setor: f.setor || (c && dados?.opcoes.setores.includes(c.setor) ? c.setor : ''), email: f.email || c?.email || '' }))
  }

  const enviar = async (e: FormEvent) => {
    e.preventDefault()
    setEnviando(true)
    try {
      const novo = await registrarChamado(form, quem)
      aoRegistrar(novo)
    } catch (falha) {
      setErros(falha instanceof ErroDaApi ? falha.erros : ['Não foi possível registrar. Confira se o servidor está no ar e tente de novo.'])
    } finally {
      setEnviando(false)
    }
  }

  const op = dados?.opcoes
  return (
    <form className="painel-form form-registro" onSubmit={enviar} aria-label="Registrar chamado" noValidate>
      <h2>Registrar chamado</h2>
      <div className="grade-campos">
        <div className="campo">
          Nº chamado<span className="campo-fixo campo-numero">{dados?.proximoNumero ?? '…'}</span>
        </div>
        <div className="campo">
          Data<span className="campo-fixo">{fmtData(agora)}</span>
        </div>
        <div className="campo">
          Hora<span className="campo-fixo">{isoHora(new Date(agora))}</span>
        </div>
      </div>

      <div className="grade-campos">
        <div className="campo-maquina">
          <label className="campo">
            Nº Semin (código da máquina) {form.semMaquina ? '' : '*'}
            <input
              type="text"
              value={form.nSemin}
              onChange={(e) => mudar({ nSemin: e.target.value.toUpperCase() })}
              disabled={form.semMaquina}
              placeholder="Ex.: IC21"
              autoComplete="off"
            />
          </label>
          {sugestoes.length > 0 && (
            <div role="listbox" aria-label="Máquinas encontradas" className="sugestoes-maquina">
              {sugestoes.map((m) => (
                <button key={m.nSemin} type="button" role="option" aria-selected={false} onClick={() => escolherMaquina(m)}>
                  <b>{m.nSemin}</b>
                  <span>
                    {m.tipo} {m.modelo} · {m.usuario ?? 'sem usuário'}
                  </span>
                </button>
              ))}
            </div>
          )}
          <span className={`nota-campo ${dica.classe}`}>{dica.texto}</span>
          <label className="caixa-marcar">
            <input type="checkbox" checked={form.semMaquina} onChange={(e) => mudar({ semMaquina: e.target.checked, nSemin: '' })} /> Sem máquina
            (senha, e-mail, acesso…)
          </label>
        </div>
        <label className="campo">
          Setor - Secretaria *
          <input
            type="text"
            list="lista-setores"
            maxLength={200}
            value={form.setor}
            onChange={(e) => mudar({ setor: e.target.value })}
            placeholder="Digite ou escolha o setor"
          />
          <span className="nota-campo">Vem da máquina; sem máquina, escolha na lista ou digite o setor.</span>
        </label>
        <datalist id="lista-setores">
          {op?.setores.map((s) => (
            <option key={s} value={s} />
          ))}
        </datalist>
      </div>

      <div className="grade-campos">
        <label className="campo">
          Contato(s) *
          <input type="text" list="lista-colaboradores" value={form.contato} onChange={(e) => mudarContato(e.target.value)} placeholder="Quem pediu" />
        </label>
        <datalist id="lista-colaboradores">
          {colaboradores.map((c) => (
            <option key={`${c.nome}-${c.ramal}`} value={c.nome} />
          ))}
        </datalist>
        <label className="campo">
          E-mail do contato
          <input type="email" value={form.email} onChange={(e) => mudar({ email: e.target.value })} placeholder="nome@exemplo.gov.br" />
        </label>
        <label className="campo">
          Problema *
          <select value={form.problema} onChange={(e) => mudar({ problema: e.target.value })}>
            <option value="">Escolha…</option>
            {op?.problemas.map((p) => (
              <option key={p} value={p}>
                {p}
              </option>
            ))}
          </select>
        </label>
      </div>

      <label className="campo">
        Descrição *
        <textarea rows={3} value={form.descricao} onChange={(e) => mudar({ descricao: e.target.value })} placeholder="O que o contato pediu (cole o texto do e-mail)" />
      </label>
      <label className="campo">
        Observação
        <input type="text" value={form.observacao} onChange={(e) => mudar({ observacao: e.target.value })} placeholder="Ex.: sala 301" />
      </label>

      <div className="grade-campos grade-campos-fim">
        {podeEscolherTecnico && (
          <label className="campo">
            Técnico
            <select value={form.tecnico} onChange={(e) => mudar({ tecnico: e.target.value })}>
              <option value="">Ninguém ainda</option>
              {tecnicos.map((t) => (
                <option key={t} value={t}>
                  {t}
                </option>
              ))}
            </select>
          </label>
        )}
        <Lista rotulo="Área" valor={form.area} opcoes={op?.areas ?? [form.area]} aoMudar={(area) => mudar({ area })} />
        <Lista rotulo="Urgência" valor={form.urgencia} opcoes={op?.urgencias ?? [form.urgencia]} aoMudar={(urgencia) => mudar({ urgencia })} />
        <Lista rotulo="Ocorrência" valor={form.ocorrencia} opcoes={op?.ocorrencias ?? [form.ocorrencia]} aoMudar={(ocorrencia) => mudar({ ocorrencia })} />
        <label className="caixa-marcar">
          <input type="checkbox" checked={form.naoComputavel} onChange={(e) => mudar({ naoComputavel: e.target.checked })} /> Não computável
        </label>
      </div>

      {erros.length > 0 && (
        <div role="alert" className="caixa-erro lista-erros">
          {erros.map((er) => (
            <span key={er}>• {er}</span>
          ))}
        </div>
      )}
      <div className="botoes">
        <button type="button" className="botao" onClick={aoCancelar}>
          Cancelar
        </button>
        <button type="submit" className="botao botao-principal" disabled={enviando || !dados}>
          Registrar
        </button>
      </div>
    </form>
  )
}

function Lista({ rotulo, valor, opcoes, aoMudar }: { rotulo: string; valor: string; opcoes: string[]; aoMudar: (v: string) => void }) {
  return (
    <label className="campo">
      {rotulo}
      <select value={valor} onChange={(e) => aoMudar(e.target.value)}>
        {opcoes.map((o) => (
          <option key={o} value={o}>
            {o}
          </option>
        ))}
      </select>
    </label>
  )
}

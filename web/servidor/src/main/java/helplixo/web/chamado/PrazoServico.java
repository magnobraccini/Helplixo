package helplixo.web.chamado;

import helplixo.web.Cargos;
import helplixo.web.Limites;
import helplixo.web.RegraVioladaException;
import helplixo.web.banco.Transacao;
import helplixo.web.calendario.CalendarioServico;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Prazo (SLA) por urgência (PROJECAO.md, fase 1, item 4; regras aprovadas em 09/12/2026).
 * - Prazo para fechar, em minutos de expediente: Urgente 2 h, Alta 4 h, Normal 2 dias úteis (12 h), Baixa 5 dias úteis (30 h).
 *   Urgência desconhecida conta como Normal.
 * - O relógio só anda no expediente (Expediente: seg a sex, 8h às 14h, sem os feriados do Calendário).
 * - "Aguardando solicitante" pausa o relógio. Pausa e retoma: o técnico do chamado ou o Chefe de TI, com motivo; vai para o andamento.
 *   Fechar o chamado encerra a pausa (ChamadoServico).
 * - "vence logo" = falta 1 hora útil ou menos. O sino avisa o técnico do chamado e o Chefe de TI.
 * - Ao fechar, o resultado (minutos usados, no prazo ou não) é gravado em prazo_resultado, para consultas posteriores
 *   direto no banco; reabrir apaga. Na subida, os fechados que ainda não têm resultado são completados.
 */
@Service
public class PrazoServico {

    public static final Map<String, Integer> MINUTOS = Map.of("Urgente", 120, "Alta", 240, "Normal", 720, "Baixa", 1800);
    static final int MINUTOS_PADRAO = 720;
    static final int AVISO_MINUTOS = 60;
    /** Um expediente inteiro (8h às 14h). */
    static final int MINUTOS_DO_DIA = 360;
    static final String CHEFE = "Chefe de TI";

    private final ChamadoRepositorio chamados;
    private final PausaRepositorio pausas;
    private final CalendarioServico calendario;
    private final Transacao transacao;
    private final Clock relogio;
    private final ResultadoPrazoRepositorio resultados;
    private static final Logger LOG = LoggerFactory.getLogger(PrazoServico.class);

    public PrazoServico(ChamadoRepositorio chamados, PausaRepositorio pausas, CalendarioServico calendario, Transacao transacao,
                        Clock relogio, ResultadoPrazoRepositorio resultados) {
        this.resultados = resultados;
        this.chamados = chamados;
        this.pausas = pausas;
        this.calendario = calendario;
        this.transacao = transacao;
        this.relogio = relogio;
    }

    public record PedidoPausa(String motivo) {}

    /** Um aviso do sino: "Chamado 177452 vence em 40 min (Urgente)". */
    public record AvisoPrazo(String numero, String situacao, long restante, String texto) {}

    // ---------- calcular ----------

    public Chamado comPrazo(Chamado c) {
        return c == null ? null : c.comPrazo(calcular(c, pausas.doChamado(c.numero()), calendario.feriados(), agora()));
    }

    public List<Chamado> comPrazo(List<Chamado> lista) {
        Map<String, List<Pausa>> porChamado = pausas.todas().stream().collect(Collectors.groupingBy(Pausa::numero));
        Predicate<LocalDate> feriados = calendario.feriados();
        LocalDateTime agora = agora();
        return lista.stream().map(c -> c.comPrazo(calcular(c, porChamado.getOrDefault(c.numero(), List.of()), feriados, agora))).toList();
    }

    static int minutosDa(String urgencia) {
        return urgencia == null ? MINUTOS_PADRAO : MINUTOS.getOrDefault(urgencia.trim(), MINUTOS_PADRAO);
    }

    /** A conta: minutos de expediente desde a abertura, menos os que ficaram em pausa. */
    static Prazo calcular(Chamado c, List<Pausa> pausasDoChamado, Predicate<LocalDate> feriados, LocalDateTime agora) {
        int total = minutosDa(c.urgencia());
        boolean fechado = c.status() == StatusChamado.FECHADO;
        LocalDateTime fim = fechado && c.fechamento() != null ? c.fechamento().em() : agora;
        long usados = Expediente.minutos(c.abertoEm(), fim, feriados);
        Pausa aberta = null;
        for (Pausa p : pausasDoChamado) {
            LocalDateTime ate = p.fim() == null || p.fim().isAfter(fim) ? fim : p.fim();
            LocalDateTime de = p.inicio().isBefore(c.abertoEm()) ? c.abertoEm() : p.inicio();
            usados -= Expediente.minutos(de, ate, feriados);
            if (p.aberta()) aberta = p;
        }
        long restante = total - Math.max(0, usados);
        if (fechado) {
            return new Prazo(total, restante, null, restante >= 0 ? "cumprido" : "fora do prazo", null);
        }
        Prazo.PausaAtual pausa = aberta == null ? null : new Prazo.PausaAtual(aberta.inicio(), aberta.motivo(), aberta.quem());
        if (pausa != null) {
            return new Prazo(total, restante, null, "pausado", pausa);
        }
        if (restante < 0) {
            return new Prazo(total, restante, null, "atrasado", null);
        }
        String situacao = restante <= AVISO_MINUTOS ? "vence logo" : "no prazo";
        return new Prazo(total, restante, Expediente.somar(agora, restante, feriados), situacao, null);
    }

    // ---------- resultado gravado no fechamento ----------

    /** Chamado acabou de fechar: grava o resultado do prazo (chamado dentro da transação do fechamento). */
    void gravarResultado(Chamado fechado) {
        resultados.gravar(resultado(fechado, pausas.doChamado(fechado.numero()), calendario.feriados()));
    }

    /** Chamado reaberto: o resultado deixa de valer até fechar de novo. */
    void apagarResultado(String numero) {
        resultados.apagar(numero);
    }

    private ResultadoPrazo resultado(Chamado c, List<Pausa> pausasDoChamado, Predicate<LocalDate> feriados) {
        Prazo p = calcular(c, pausasDoChamado, feriados, agora());
        return new ResultadoPrazo(c.numero(), c.urgencia(), p.minutos(), p.minutos() - p.restante(), p.restante() >= 0, c.fechamento().em());
    }

    /** Na subida: completa os chamados fechados que ainda não têm resultado (ex.: fechados antes desta versão). */
    @EventListener(ApplicationReadyEvent.class)
    public void completarResultados() {
        try {
            Set<String> feitos = resultados.todos().stream().map(ResultadoPrazo::numero).collect(Collectors.toSet());
            List<Chamado> faltam = chamados.buscar(LocalDateTime.of(2000, 1, 1, 0, 0), agora().plusDays(1), StatusChamado.FECHADO).stream()
                    .filter(c -> c.fechamento() != null && !feitos.contains(c.numero())).toList();
            if (faltam.isEmpty()) return;
            Map<String, List<Pausa>> porChamado = pausas.todas().stream().collect(Collectors.groupingBy(Pausa::numero));
            Predicate<LocalDate> feriados = calendario.feriados();
            faltam.forEach(c -> resultados.gravar(resultado(c, porChamado.getOrDefault(c.numero(), List.of()), feriados)));
            LOG.info("Prazo: resultado gravado para {} chamado(s) fechado(s) que ainda não tinham.", faltam.size());
        } catch (RuntimeException e) {
            // não impede o sistema de subir; tenta de novo na próxima subida
            LOG.error("Não consegui completar os resultados do prazo.", e);
        }
    }

    // ---------- pausar e retomar ----------

    public Chamado pausar(Chamado atual, PedidoPausa pedido, String usuario, String cargo) {
        String quem = conferirQuem(atual, usuario, cargo);
        if (atual.status() == StatusChamado.FECHADO) {
            throw new RegraVioladaException(List.of("O chamado está fechado: não há prazo correndo para pausar."));
        }
        String motivo = pedido == null || pedido.motivo() == null ? "" : pedido.motivo().trim();
        List<String> erros = new ArrayList<>();
        if (motivo.length() < 5) erros.add("Escreva o motivo da pausa (pelo menos 5 letras), ex.: o usuário vai trazer o equipamento.");
        Limites.conferir(erros, motivo, Limites.CURTO, "O motivo");
        if (!erros.isEmpty()) throw new RegraVioladaException(erros);
        if (pausas.doChamado(atual.numero()).stream().anyMatch(Pausa::aberta)) {
            throw new RegraVioladaException(List.of("O prazo deste chamado já está pausado."));
        }
        LocalDateTime agora = agora();
        var nota = new Chamado.Anotacao("Aguardando solicitante: " + motivo + " (prazo pausado).", agora, quem);
        Chamado salvo = atual.com(atual.status(), atual.andamentoMais(List.of(nota)), atual.fechamento(), atual.tecnico());
        transacao.executar(() -> {
            chamados.salvar(salvo);
            pausas.abrir(new Pausa(atual.numero(), agora, null, motivo, quem, null));
        });
        return comPrazo(salvo);
    }

    public Chamado retomar(Chamado atual, String usuario, String cargo) {
        String quem = conferirQuem(atual, usuario, cargo);
        if (pausas.doChamado(atual.numero()).stream().noneMatch(Pausa::aberta)) {
            throw new RegraVioladaException(List.of("O prazo deste chamado não está pausado."));
        }
        LocalDateTime agora = agora();
        var nota = new Chamado.Anotacao("Prazo retomado: o solicitante respondeu.", agora, quem);
        Chamado salvo = atual.com(atual.status(), atual.andamentoMais(List.of(nota)), atual.fechamento(), atual.tecnico());
        transacao.executar(() -> {
            chamados.salvar(salvo);
            pausas.fechar(atual.numero(), agora, quem);
        });
        return comPrazo(salvo);
    }

    /** Só o técnico do chamado ou o Chefe de TI. */
    private static String conferirQuem(Chamado c, String usuario, String cargo) {
        if (!Cargos.existe(cargo) || usuario == null || usuario.isBlank()) {
            throw new RegraVioladaException(List.of("Informe quem está fazendo (nome e cargo)."));
        }
        if (!CHEFE.equals(cargo) && !doChamado(c, usuario)) {
            throw new RegraVioladaException(List.of("Só o técnico do chamado ou o Chefe de TI pausa e retoma o prazo."));
        }
        return usuario.trim();
    }

    private static boolean doChamado(Chamado c, String usuario) {
        return c.tecnico() != null && c.tecnico().trim().equalsIgnoreCase(usuario.trim());
    }

    // ---------- sino ----------

    /** Chamados abertos ou em andamento que vencem em até 1 hora útil ou já venceram: os do técnico; todos, para o Chefe de TI. */
    public List<AvisoPrazo> avisos(String usuario, String cargo) {
        if (usuario == null || usuario.isBlank() || !Cargos.existe(cargo)) return List.of();
        boolean chefe = CHEFE.equals(cargo);
        LocalDateTime desde = LocalDateTime.of(2000, 1, 1, 0, 0);
        LocalDateTime ate = agora().plusDays(1);
        List<Chamado> abertos = new ArrayList<>(chamados.buscar(desde, ate, StatusChamado.ABERTO));
        abertos.addAll(chamados.buscar(desde, ate, StatusChamado.EM_ANDAMENTO));
        return comPrazo(abertos.stream().filter(c -> !c.naoComputavel() && (chefe || doChamado(c, usuario))).toList()).stream()
                .filter(c -> c.prazo().situacao().equals("vence logo") || c.prazo().situacao().equals("atrasado"))
                .sorted(Comparator.comparingLong(c -> c.prazo().restante()))
                .map(PrazoServico::aviso)
                .toList();
    }

    private static AvisoPrazo aviso(Chamado c) {
        Prazo p = c.prazo();
        String quando = p.restante() < 0 ? "está atrasado " + duracao(-p.restante()) : "vence em " + duracao(p.restante());
        String texto = "Chamado " + c.numero() + " " + quando + " (" + c.urgencia() + ", " + c.setor() + ")";
        return new AvisoPrazo(c.numero(), p.situacao(), p.restante(), texto);
    }

    /**
     * Em tempo de expediente: 45 → "45 min"; 130 → "2h10"; a partir de um expediente inteiro (6 h), em dias úteis:
     * 360 → "1 dia útil"; 3774 → "10 dias úteis e 2h".
     */
    static String duracao(long minutos) {
        if (minutos < 60) return minutos + " min";
        if (minutos < MINUTOS_DO_DIA) {
            long h = minutos / 60;
            long m = minutos % 60;
            return m == 0 ? h + "h" : h + "h" + String.format("%02d", m);
        }
        long d = minutos / MINUTOS_DO_DIA;
        long h = (minutos % MINUTOS_DO_DIA) / 60;
        String dias = d == 1 ? "1 dia útil" : d + " dias úteis";
        return h == 0 ? dias : dias + " e " + h + "h";
    }

    private LocalDateTime agora() {
        return LocalDateTime.now(relogio).withSecond(0).withNano(0);
    }
}

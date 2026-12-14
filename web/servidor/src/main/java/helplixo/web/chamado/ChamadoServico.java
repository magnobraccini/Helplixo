package helplixo.web.chamado;

import helplixo.web.banco.Transacao;
import helplixo.web.Limites;
import helplixo.web.RegraVioladaException;
import helplixo.web.estoque.EstoqueServico;
import helplixo.web.inventario.InventarioServico;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Regras do formulário único do chamado (aba Resultado).
 * O status escolhido decide o que acontece:
 * - Aberto / Em andamento: registra a anotação e muda o status; num chamado fechado, reabre.
 * - Fechado: fecha com o resultado final.
 */
@Service
public class ChamadoServico {

    static final int MINIMO_FECHAMENTO = 10;
    static final int TOLERANCIA_FUTURO_MIN = 5;
    private static final List<String> REPETIDOS_DO_FORMULARIO =
            List.of("Escolha o técnico.", "Informe a data e a hora.", "A data e a hora não podem estar no futuro.");
    private static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm");

    private final ChamadoRepositorio repositorio;
    private final InventarioServico inventario;
    private final Clock relogio;
    private final Transacao transacao;
    private final PausaRepositorio pausas;
    private final PrazoServico prazos;
    private final EstoqueServico estoque;

    public ChamadoServico(ChamadoRepositorio repositorio, InventarioServico inventario, Clock relogio, Transacao transacao,
                          PausaRepositorio pausas, PrazoServico prazos, EstoqueServico estoque) {
        this.estoque = estoque;
        this.transacao = transacao;
        this.pausas = pausas;
        this.prazos = prazos;
        this.repositorio = repositorio;
        this.inventario = inventario;
        this.relogio = relogio;
    }

    /**
     * O que a tela manda ao salvar o formulário. movimentacao é opcional (null = não houve).
     * pecas: "Peças usadas" (opcional): a baixa no estoque grava junto com o chamado.
     */
    public record PedidoResultado(String status, String anotacao, LocalDateTime quando, String tecnico, Movimentacao movimentacao,
                                  List<EstoqueServico.PedidoPeca> pecas) {}

    /** "Houve movimentação de equipamento": a máquina, para onde foi e por quê. Data, hora e técnico são os do formulário. */
    public record Movimentacao(String nSemin, String destino, String motivo) {}

    /** O chamado como ficou, mais avisos que não impedem salvar (ex.: fora do expediente). */
    public record Resultado(Chamado chamado, List<String> avisos) {}

    public Resultado registrar(Chamado atual, PedidoResultado pedido) {
        return registrar(atual, pedido, null, null);
    }

    /** usuario e cargo: quem está logado; só contam para a baixa das peças (Técnico e Chefe de TI). */
    public Resultado registrar(Chamado atual, PedidoResultado pedido, String usuario, String cargo) {
        List<String> erros = new ArrayList<>();
        StatusChamado novo = null;
        try {
            novo = pedido.status() == null ? null : StatusChamado.de(pedido.status());
        } catch (IllegalArgumentException e) {
            erros.add(e.getMessage());
        }
        if (novo == null && erros.isEmpty()) {
            erros.add("Escolha o status: Aberto, Em andamento ou Fechado.");
        }
        String texto = pedido.anotacao() == null ? "" : pedido.anotacao().trim();
        boolean fechar = novo == StatusChamado.FECHADO;

        // a anotação só é obrigatória para fechar
        if (fechar && texto.length() < MINIMO_FECHAMENTO) {
            erros.add("Para fechar, descreva o que foi feito (pelo menos " + MINIMO_FECHAMENTO + " letras).");
        }
        if (novo != null && !fechar && texto.isEmpty() && novo == atual.status()) {
            erros.add("Escreva uma anotação ou escolha outro status.");
        }
        if (pedido.tecnico() == null || pedido.tecnico().isBlank()) {
            erros.add(fechar ? "Escolha o técnico que realizou." : "Escolha o técnico.");
        } else {
            Limites.conferir(erros, pedido.tecnico().trim(), Limites.CURTO, "O técnico");
        }
        Limites.conferir(erros, texto, Limites.LONGO, "A anotação");
        // horário: não pode estar no futuro nem antes da abertura
        LocalDateTime agora = LocalDateTime.now(relogio);
        LocalDateTime quando = pedido.quando();
        if (quando == null) {
            erros.add("Informe a data e a hora.");
        } else {
            if (quando.isAfter(agora.plusMinutes(TOLERANCIA_FUTURO_MIN))) {
                erros.add("A data e a hora não podem estar no futuro.");
            }
            if (quando.isBefore(atual.abertoEm())) {
                erros.add("A data e a hora precisam ser depois da abertura do chamado (" + DATA_HORA.format(atual.abertoEm()) + ").");
            }
        }
        // A movimentação é conferida junto: se algo estiver errado, nada é gravado (nem o chamado, nem a máquina).
        InventarioServico.PedidoMovimentacao movimentacao = null;
        if (pedido.movimentacao() != null) {
            Movimentacao m = pedido.movimentacao();
            movimentacao = new InventarioServico.PedidoMovimentacao(m.destino(), m.motivo(), quando, pedido.tecnico(), atual.numero());
            // técnico e horário já foram conferidos acima, com as palavras do formulário do chamado
            inventario.conferirMovimentacao(m.nSemin(), movimentacao).stream()
                    .filter(e -> !REPETIDOS_DO_FORMULARIO.contains(e))
                    .forEach(erros::add);
        }
        // As peças também: sem saldo ou sem permissão, nada é gravado.
        EstoqueServico.BaixaDePecas pecas = estoque.conferirPecas(pedido.pecas(), usuario, cargo, erros);
        if (!erros.isEmpty()) {
            throw new RegraVioladaException(new ArrayList<>(new LinkedHashSet<>(erros)));
        }

        String tecnico = pedido.tecnico().trim();
        Chamado salvo;
        if (fechar && atual.status() != StatusChamado.FECHADO) {
            List<Chamado.Anotacao> dasPecas = pecas.vazia() ? List.of() : List.of(new Chamado.Anotacao(pecas.anotacao(), quando, tecnico));
            salvo = atual.com(StatusChamado.FECHADO, atual.andamentoMais(dasPecas), new Chamado.Fechamento(texto, quando, tecnico), tecnicoOu(atual, tecnico));
        } else {
            boolean reabre = atual.status() == StatusChamado.FECHADO && !fechar;
            List<Chamado.Anotacao> novas = new ArrayList<>();
            if (reabre && atual.fechamento() != null) {
                Chamado.Fechamento f = atual.fechamento();
                novas.add(new Chamado.Anotacao("Fechado antes por " + f.tecnico() + ": " + f.descricao(), f.em(), f.tecnico()));
            }
            String linha = reabre ? "Reaberto" + (texto.isEmpty() ? "" : ": " + texto)
                    : (texto.isEmpty() ? "Status: " + novo.rotulo().toLowerCase() + "." : texto);
            novas.add(new Chamado.Anotacao(linha, quando, tecnico));
            if (!pecas.vazia()) novas.add(new Chamado.Anotacao(pecas.anotacao(), quando, tecnico));
            // anotação num chamado que continua fechado mantém o fechamento
            Chamado.Fechamento fechamento = fechar ? atual.fechamento() : null;
            salvo = atual.com(novo, atual.andamentoMais(novas), fechamento, tecnicoOu(atual, tecnico));
        }
        // o chamado e a movimentação da máquina entram juntos: se um falhar, o banco desfaz o outro
        Chamado gravar = salvo;
        InventarioServico.PedidoMovimentacao mover = movimentacao;
        transacao.executar(() -> {
            // primeiro a baixa (confere o saldo de novo, já com a trava do estoque): sem saldo, nada do resto é gravado
            estoque.baixarPecas(pecas, gravar);
            repositorio.salvar(gravar);
            // fechar encerra a pausa "Aguardando solicitante", se houver (o prazo para de contar no fechamento)
            if (gravar.status() == StatusChamado.FECHADO && atual.status() != StatusChamado.FECHADO) {
                pausas.fechar(gravar.numero(), quando, "");
                // o resultado do prazo fica gravado para consultas posteriores
                prazos.gravarResultado(gravar);
            }
            if (atual.status() == StatusChamado.FECHADO && gravar.status() != StatusChamado.FECHADO) {
                prazos.apagarResultado(gravar.numero());
            }
            if (mover != null) {
                inventario.movimentar(pedido.movimentacao().nSemin().trim().toUpperCase(), mover);
            }
        });
        return new Resultado(salvo, avisosDoHorario(quando));
    }

    private static String tecnicoOu(Chamado c, String tecnico) {
        return c.tecnico() == null || c.tecnico().isBlank() ? tecnico : c.tecnico();
    }

    /** Expediente: segunda a sexta, 8h às 14h. Fora dele é só um aviso, nunca um bloqueio. */
    static List<String> avisosDoHorario(LocalDateTime quando) {
        DayOfWeek dia = quando.getDayOfWeek();
        int hora = quando.getHour();
        boolean noExpediente = dia != DayOfWeek.SATURDAY && dia != DayOfWeek.SUNDAY && hora >= 8 && hora < 14;
        return noExpediente ? List.of() : List.of("Fora do expediente (segunda a sexta, 8h às 14h). Confira se está certo.");
    }
}

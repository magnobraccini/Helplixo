package helplixo.web.trilha;

import helplixo.web.Cargos;
import helplixo.web.inventario.InventarioController;
import helplixo.web.login.FiltroDeSessao;
import helplixo.web.login.SessaoServico.Usuario;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Trilha de auditoria (PROJECAO.md, fase 1, item 2): quem fez o quê e quando, no que não tem histórico próprio
 * (Admin, login, modo edição, contatos, calendário, processos, anexos). O andamento do chamado e o histórico da
 * máquina continuam onde estão. Só se lê: ninguém altera nem apaga, nem o administrador.
 *
 * Quem fez vem da sessão (ou dos cabeçalhos X-Usuario/X-Cargo, quando o login está desligado nos testes).
 * Se gravar falhar, a ação do usuário não é desfeita: o evento inteiro vai para o log como erro.
 */
@Service
public class Trilha {

    private static final Logger LOG = LoggerFactory.getLogger(Trilha.class);
    /** Textos longos (uma descrição inteira) são cortados: a trilha guarda o fato, não o documento. */
    static final int MAXIMO = 500;
    public static final int POR_PAGINA = 100;
    static final Set<String> TIPOS = Set.of(Evento.USUARIO, Evento.SESSAO, Evento.EDICAO, Evento.CONTATO, Evento.CALENDARIO,
            Evento.PROCESSO, Evento.ANEXO, Evento.CADASTRO, Evento.ESTOQUE);

    private final EventoRepositorio eventos;
    private final Clock relogio;

    public Trilha(EventoRepositorio eventos, Clock relogio) {
        this.eventos = eventos;
        this.relogio = relogio;
    }

    /** Registra em nome de quem fez o pedido atual. */
    public void registrar(String tipo, String acao, String objeto, String detalhe) {
        String[] quem = quemDoPedido();
        registrar(quem[0], quem[1], tipo, acao, objeto, detalhe);
    }

    /** Registra com quem fez dito explicitamente (no login, a sessão ainda não existe no pedido). */
    public void registrar(String quem, String cargo, String tipo, String acao, String objeto, String detalhe) {
        Evento e = new Evento(0, LocalDateTime.now(relogio).withNano(0), cortar(vazioVira(quem, "não identificado")), cortar(cargo),
                tipo, acao, cortar(vazioVira(objeto, "—")), cortar(detalhe));
        try {
            eventos.guardar(e);
        } catch (RuntimeException falha) {
            LOG.error("Trilha: não consegui gravar o evento {}", e, falha);
        }
    }

    public List<Evento> buscar(String tipo, String texto, Long antesDe) {
        String t = tipo == null || tipo.isBlank() ? null : tipo.trim();
        if (t != null && !TIPOS.contains(t)) t = "-"; // tipo desconhecido: nada (em vez de tudo)
        String q = texto == null ? null : texto.trim();
        return eventos.buscar(t, q == null || q.isEmpty() ? null : cortar(q), antesDe, POR_PAGINA);
    }

    /** "campo: antes → depois", ou null se não mudou. */
    public static String mudou(String campo, Object antes, Object depois) {
        if (Objects.equals(antes, depois)) return null;
        return campo + ": " + mostrar(antes) + " → " + mostrar(depois);
    }

    /** Junta as partes que não são nulas com "; " (null se todas forem). */
    public static String juntar(String... partes) {
        String r = Arrays.stream(partes).filter(Objects::nonNull).collect(Collectors.joining("; "));
        return r.isEmpty() ? null : r;
    }

    private static String mostrar(Object v) {
        if (v == null || (v instanceof String s && s.isBlank())) return "(vazio)";
        if (v instanceof Boolean b) return b ? "sim" : "não";
        return v.toString();
    }

    private static String vazioVira(String s, String padrao) {
        return s == null || s.isBlank() ? padrao : s.trim();
    }

    private static String cortar(String s) {
        if (s == null) return null;
        return s.length() <= MAXIMO ? s : s.substring(0, MAXIMO - 1) + "…";
    }

    /** {nome, cargo} de quem fez o pedido em andamento. */
    private static String[] quemDoPedido() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes atributos)) {
            return new String[] {"sistema", null};
        }
        HttpServletRequest pedido = atributos.getRequest();
        if (pedido.getAttribute(FiltroDeSessao.ATRIBUTO) instanceof Usuario u) {
            return new String[] {u.nome(), u.cargo()};
        }
        String cargo = pedido.getHeader(Cargos.CABECALHO);
        return new String[] {pedido.getHeader(InventarioController.CABECALHO_USUARIO), Cargos.existe(cargo) ? cargo : null};
    }
}

package helplixo.web.trilha;

import helplixo.web.login.AdministracaoServico;
import helplixo.web.login.FiltroDeSessao;
import helplixo.web.login.SessaoServico.Usuario;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * GET /api/admin/trilha?tipo=usuario&q=texto&antes=123 — a trilha de auditoria, só para administrador ativo (no Helplixo Admin).
 * Os mais novos primeiro, de 100 em 100; "mais" diz se há página seguinte (antes = id do último da página).
 * Não existe rota para alterar nem apagar.
 */
@RestController
public class TrilhaController {

    public record Pagina(List<Evento> eventos, boolean mais) {}

    private final Trilha trilha;
    private final AdministracaoServico admin;

    public TrilhaController(Trilha trilha, AdministracaoServico admin) {
        this.trilha = trilha;
        this.admin = admin;
    }

    @GetMapping("/api/admin/trilha")
    public Pagina buscar(@RequestAttribute(name = FiltroDeSessao.ATRIBUTO, required = false) Usuario quem,
                         @RequestParam(required = false) String tipo, @RequestParam(required = false) String q,
                         @RequestParam(required = false) Long antes) {
        admin.exigirAdministrador(quem);
        List<Evento> eventos = trilha.buscar(tipo, q, antes);
        return new Pagina(eventos, eventos.size() == Trilha.POR_PAGINA);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, List<String>>> recusado(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("erros", List.of(e.getReason() == null ? "Recusado." : e.getReason())));
    }
}

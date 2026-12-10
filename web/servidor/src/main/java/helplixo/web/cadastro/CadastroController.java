package helplixo.web.cadastro;

import helplixo.web.login.AdministracaoServico;
import helplixo.web.login.FiltroDeSessao;
import helplixo.web.login.SessaoServico.Usuario;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * GET  /api/cadastros                      listas ativas (setores, problemas, áreas, ocorrências, locais), para todas as telas
 * GET  /api/admin/cadastros                tudo, com os desativados (só administrador)
 * POST /api/admin/cadastros                {lista, nome}: adiciona
 * POST /api/admin/cadastros/desativar      {lista, nome}
 * POST /api/admin/cadastros/reativar       {lista, nome}
 * Não existe apagar nem renomear.
 */
@RestController
public class CadastroController {

    public record Pedido(String lista, String nome) {}

    public record ListaAdmin(String lista, String nome, List<Cadastro> itens) {}

    private final CadastroServico cadastros;
    private final AdministracaoServico admin;

    public CadastroController(CadastroServico cadastros, AdministracaoServico admin) {
        this.cadastros = cadastros;
        this.admin = admin;
    }

    @GetMapping("/api/cadastros")
    public CadastroServico.Listas listas() {
        return cadastros.listas();
    }

    @GetMapping("/api/admin/cadastros")
    public List<ListaAdmin> todos(@RequestAttribute(name = FiltroDeSessao.ATRIBUTO, required = false) Usuario quem) {
        admin.exigirAdministrador(quem);
        List<Cadastro> todos = cadastros.todos();
        return Cadastro.LISTAS.entrySet().stream()
                .map(e -> new ListaAdmin(e.getKey(), e.getValue(), todos.stream().filter(c -> c.lista().equals(e.getKey())).toList()))
                .toList();
    }

    @PostMapping("/api/admin/cadastros")
    @ResponseStatus(HttpStatus.CREATED)
    public Cadastro adicionar(@RequestAttribute(name = FiltroDeSessao.ATRIBUTO, required = false) Usuario quem, @RequestBody Pedido p) {
        admin.exigirAdministrador(quem);
        return cadastros.adicionar(p.lista(), p.nome(), quem);
    }

    @PostMapping("/api/admin/cadastros/desativar")
    public Cadastro desativar(@RequestAttribute(name = FiltroDeSessao.ATRIBUTO, required = false) Usuario quem, @RequestBody Pedido p) {
        admin.exigirAdministrador(quem);
        return cadastros.desativar(p.lista(), p.nome(), quem);
    }

    @PostMapping("/api/admin/cadastros/reativar")
    public Cadastro reativar(@RequestAttribute(name = FiltroDeSessao.ATRIBUTO, required = false) Usuario quem, @RequestBody Pedido p) {
        admin.exigirAdministrador(quem);
        return cadastros.reativar(p.lista(), p.nome(), quem);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, List<String>>> recusado(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("erros", List.of(e.getReason() == null ? "Recusado." : e.getReason())));
    }
}

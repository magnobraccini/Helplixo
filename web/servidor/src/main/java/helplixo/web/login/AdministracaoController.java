package helplixo.web.login;

import helplixo.web.login.AdministracaoServico.ComSenha;
import helplixo.web.login.AdministracaoServico.Linha;
import helplixo.web.login.AdministracaoServico.PedidoConta;
import helplixo.web.login.SessaoServico.Usuario;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * API do Helplixo Admin (/api/admin). Todo pedido exige sessão de um administrador ativo: sem isso, 403,
 * mesmo que a pessoa tenha o app instalado.
 * GET /usuarios · POST /usuarios · PUT /usuarios/{login} · POST /usuarios/{login}/senha · /desativar · /reativar
 */
@RestController
@RequestMapping("/api/admin")
public class AdministracaoController {

    private final AdministracaoServico admin;

    public AdministracaoController(AdministracaoServico admin) {
        this.admin = admin;
    }

    private Usuario administrador(Usuario quem) {
        admin.exigirAdministrador(quem);
        return quem;
    }

    @GetMapping("/usuarios")
    public List<Linha> listar(@RequestAttribute(name = FiltroDeSessao.ATRIBUTO, required = false) Usuario quem) {
        administrador(quem);
        return admin.listar();
    }

    @PostMapping("/usuarios")
    public ResponseEntity<ComSenha> criar(@RequestAttribute(name = FiltroDeSessao.ATRIBUTO, required = false) Usuario quem, @RequestBody PedidoConta p) {
        return ResponseEntity.status(HttpStatus.CREATED).body(admin.criar(p, administrador(quem)));
    }

    @PutMapping("/usuarios/{login}")
    public Linha editar(@RequestAttribute(name = FiltroDeSessao.ATRIBUTO, required = false) Usuario quem, @PathVariable String login,
                        @RequestBody PedidoConta p) {
        return admin.editar(login, p, administrador(quem));
    }

    @PostMapping("/usuarios/{login}/senha")
    public ComSenha redefinirSenha(@RequestAttribute(name = FiltroDeSessao.ATRIBUTO, required = false) Usuario quem, @PathVariable String login) {
        return admin.redefinirSenha(login, administrador(quem));
    }

    @PostMapping("/usuarios/{login}/desativar")
    public Linha desativar(@RequestAttribute(name = FiltroDeSessao.ATRIBUTO, required = false) Usuario quem, @PathVariable String login) {
        return admin.desativar(login, administrador(quem));
    }

    @PostMapping("/usuarios/{login}/reativar")
    public Linha reativar(@RequestAttribute(name = FiltroDeSessao.ATRIBUTO, required = false) Usuario quem, @PathVariable String login) {
        return admin.reativar(login, administrador(quem));
    }

    /** 403 e 404 no formato de sempre: {"erros": [...]}. */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, List<String>>> recusado(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("erros", List.of(e.getReason() == null ? "Recusado." : e.getReason())));
    }
}

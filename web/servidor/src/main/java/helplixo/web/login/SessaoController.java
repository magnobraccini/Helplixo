package helplixo.web.login;

import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Login: POST /api/sessao/entrar {"usuario","senha"} → {"chave","validaAte","usuario"}.
 * As outras chamadas mandam "Authorization: Bearer <chave>". GET /api/sessao diz quem está entrando; POST /api/sessao/sair encerra.
 */
@RestController
@RequestMapping("/api")
public class SessaoController {

    private final SessaoServico sessoes;
    private final boolean cookieSeguro;

    /** cookieSeguro: o navegador só manda o cookie por HTTPS. Ligado na nuvem; desligado no localhost, que usa HTTP. */
    public SessaoController(SessaoServico sessoes, @Value("${helplixo.login.cookie-seguro:false}") boolean cookieSeguro) {
        this.sessoes = sessoes;
        this.cookieSeguro = cookieSeguro;
    }

    public record PedidoEntrada(String usuario, String senha) {}

    public record PedidoSenha(String atual, String nova) {}

    /**
     * Além de devolver a chave, grava o cookie da sessão: imagens e downloads (que não mandam o cabeçalho
     * Authorization) também passam. HttpOnly: o JavaScript da página não lê o cookie. SameSite=Strict: outros sites não o usam.
     */
    @PostMapping("/sessao/entrar")
    public ResponseEntity<SessaoServico.Sessao> entrar(@RequestBody PedidoEntrada p) {
        SessaoServico.Sessao s = sessoes.entrar(p.usuario(), p.senha());
        long segundos = sessoes.validade().toSeconds();
        return ResponseEntity.ok().header("Set-Cookie", cookie(s.chave(), segundos)).body(s);
    }

    private String cookie(String valor, long segundos) {
        return ResponseCookie.from(FiltroDeSessao.COOKIE, valor).httpOnly(true).secure(cookieSeguro).sameSite("Strict").path("/api").maxAge(segundos).build().toString();
    }

    @GetMapping("/sessao")
    public SessaoServico.Usuario quem(@RequestAttribute(name = FiltroDeSessao.ATRIBUTO, required = false) SessaoServico.Usuario usuario) {
        if (usuario == null) throw new SessaoServico.LoginRecusado("Entre com seu usuário e senha.");
        return usuario;
    }

    @PostMapping("/sessao/sair")
    public ResponseEntity<Void> sair(@RequestHeader(value = "Authorization", required = false) String autorizacao,
                                     @CookieValue(value = FiltroDeSessao.COOKIE, required = false) String doCookie) {
        sessoes.sair(FiltroDeSessao.chaveDe(autorizacao));
        sessoes.sair(doCookie);
        return ResponseEntity.noContent().header("Set-Cookie", cookie("", 0)).build();
    }

    @PostMapping("/sessao/senha")
    public ResponseEntity<Void> trocarSenha(@RequestAttribute(name = FiltroDeSessao.ATRIBUTO, required = false) SessaoServico.Usuario usuario,
                                            @RequestBody PedidoSenha p) {
        if (usuario == null) throw new SessaoServico.LoginRecusado("Entre com seu usuário e senha.");
        sessoes.trocarSenha(usuario, p.atual(), p.nova());
        return ResponseEntity.noContent().build();
    }

    /** Quem pode receber chamados: as listas de técnico das telas. */
    @GetMapping("/usuarios/tecnicos")
    public List<String> tecnicos() {
        return sessoes.tecnicos();
    }

    @ExceptionHandler(SessaoServico.LoginRecusado.class)
    public ResponseEntity<Map<String, List<String>>> recusado(SessaoServico.LoginRecusado e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("erros", List.of(e.getMessage())));
    }
}

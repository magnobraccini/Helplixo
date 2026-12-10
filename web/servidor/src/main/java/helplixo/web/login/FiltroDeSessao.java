package helplixo.web.login;

import helplixo.web.Cargos;
import helplixo.web.inventario.InventarioController;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

/**
 * Porteiro da API. Com o login ligado (o normal):
 * - Sem sessão válida, só passam /api/saude e /api/sessao/entrar; o resto recebe 401.
 * - Com sessão, quem fez cada ação vem da sessão: os cabeçalhos X-Usuario e X-Cargo mandados pelo navegador são
 *   trocados pelos da sessão. Assim ninguém se passa por outro cargo mexendo nos cabeçalhos.
 * helplixo.login.obrigatorio=false só existe para os testes antigos, que mandam os cabeçalhos direto.
 */
@Component
public class FiltroDeSessao extends OncePerRequestFilter {

    public static final String ATRIBUTO = "helplixo.usuario";
    public static final String COOKIE = "helplixo_sessao";
    private static final Set<String> LIVRES = Set.of("/api/saude", "/api/sessao/entrar");

    private static final Set<String> COM_SENHA_TEMPORARIA = Set.of("/api/saude", "/api/sessao", "/api/sessao/senha", "/api/sessao/sair");

    private final SessaoServico sessoes;
    private final boolean obrigatorio;

    public FiltroDeSessao(SessaoServico sessoes, @Value("${helplixo.login.obrigatorio:true}") boolean obrigatorio) {
        this.sessoes = sessoes;
        this.obrigatorio = obrigatorio;
    }

    /**
     * O endereço como o Spring o entende: já decodificado e sem ";x=1". Comparar o endereço cru deixava
     * "/%61pi/chamados" (= /api/chamados) passar sem login.
     */
    private static String caminho(HttpServletRequest pedido) {
        return new UrlPathHelper().getPathWithinApplication(pedido);
    }

    static String chaveDe(String autorizacao) {
        return autorizacao != null && autorizacao.startsWith("Bearer ") ? autorizacao.substring(7).trim() : null;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest pedido) {
        return !caminho(pedido).startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest pedido, HttpServletResponse resposta, FilterChain cadeia) throws ServletException, IOException {
        // a chave vem no cabeçalho Authorization ou, para imagens e downloads, no cookie da sessão
        String chave = chaveDe(pedido.getHeader("Authorization"));
        if (chave == null && pedido.getCookies() != null) {
            for (var c : pedido.getCookies()) if (COOKIE.equals(c.getName())) chave = c.getValue();
        }
        Optional<SessaoServico.Usuario> usuario = sessoes.sessao(chave).map(SessaoServico.Sessao::usuario);
        if (usuario.isPresent()) {
            // senha temporária: até trocar, só dá para ver quem é, trocar a senha e sair
            if (usuario.get().trocarSenha() && !COM_SENHA_TEMPORARIA.contains(caminho(pedido))) {
                recusar(resposta, HttpServletResponse.SC_FORBIDDEN, "Troque a senha temporária antes de continuar.");
                return;
            }
            pedido.setAttribute(ATRIBUTO, usuario.get());
            cadeia.doFilter(new ComQuem(pedido, usuario.get()), resposta);
            return;
        }
        if (!obrigatorio || LIVRES.contains(caminho(pedido))) {
            cadeia.doFilter(pedido, resposta);
            return;
        }
        recusar(resposta, HttpServletResponse.SC_UNAUTHORIZED, "Entre com seu usuário e senha.");
    }

    private static void recusar(HttpServletResponse resposta, int status, String mensagem) throws IOException {
        resposta.setStatus(status);
        resposta.setContentType("application/json");
        resposta.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resposta.getWriter().write("{\"erros\":[\"" + mensagem + "\"]}"); // mensagens fixas, sem aspas: JSON seguro
    }

    /** O mesmo pedido, mas com X-Usuario e X-Cargo vindos da sessão. */
    private static final class ComQuem extends HttpServletRequestWrapper {
        private final SessaoServico.Usuario usuario;

        ComQuem(HttpServletRequest pedido, SessaoServico.Usuario usuario) {
            super(pedido);
            this.usuario = usuario;
        }

        private String trocado(String nome) {
            if (InventarioController.CABECALHO_USUARIO.equalsIgnoreCase(nome)) return usuario.nome();
            if (Cargos.CABECALHO.equalsIgnoreCase(nome)) return usuario.cargo();
            return null;
        }

        @Override
        public String getHeader(String nome) {
            String t = trocado(nome);
            return t != null ? t : super.getHeader(nome);
        }

        @Override
        public Enumeration<String> getHeaders(String nome) {
            String t = trocado(nome);
            return t != null ? Collections.enumeration(Set.of(t)) : super.getHeaders(nome);
        }

        @Override
        public Enumeration<String> getHeaderNames() {
            Set<String> nomes = new LinkedHashSet<>(Collections.list(super.getHeaderNames()));
            nomes.add(InventarioController.CABECALHO_USUARIO);
            nomes.add(Cargos.CABECALHO);
            return Collections.enumeration(nomes);
        }
    }
}

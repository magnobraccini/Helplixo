package helplixo.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

/**
 * Proteções de todo pedido, antes até do login (por isso a ordem alta):
 * 1. Cabeçalhos que mandam o navegador se defender: não "adivinhar" o tipo de arquivo (um .png com HTML dentro
 *    não vira página), não abrir o Helplixo dentro de outro site (clickjacking), só rodar código do próprio Helplixo (CSP).
 * 2. Respostas da API não ficam guardadas no cache do navegador (dados de chamados num computador compartilhado).
 * 3. Limite de tamanho para os dados em JSON: ninguém derruba o servidor mandando um texto gigante.
 *    Os arquivos (multipart) têm os limites próprios do spring.servlet.multipart.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class FiltroDeProtecao extends OncePerRequestFilter {

    /** Telas: só scripts do próprio endereço; estilos inline (React) e as fontes do Google; imagens também de https. */
    static final String CSP_TELAS = "default-src 'self'; script-src 'self'; "
            + "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; font-src 'self' https://fonts.gstatic.com; "
            + "img-src 'self' data: blob: https:; connect-src 'self'; object-src 'none'; base-uri 'self'; "
            + "form-action 'self'; frame-ancestors 'none'";
    /** API: devolve dados e arquivos, nunca páginas. Se algo for aberto direto, nada roda. */
    static final String CSP_API = "default-src 'none'; img-src 'self'; style-src 'unsafe-inline'; frame-ancestors 'none'; sandbox";

    private final long maximoJson;

    public FiltroDeProtecao(@Value("${helplixo.limites.json-kb:1024}") long maximoJsonKb) {
        this.maximoJson = maximoJsonKb * 1024;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest pedido, HttpServletResponse resposta, FilterChain cadeia)
            throws ServletException, IOException {
        boolean api = new UrlPathHelper().getPathWithinApplication(pedido).startsWith("/api/");
        resposta.setHeader("X-Content-Type-Options", "nosniff");
        resposta.setHeader("X-Frame-Options", "DENY");
        resposta.setHeader("Referrer-Policy", "same-origin");
        resposta.setHeader("Permissions-Policy", "camera=(), microphone=(), geolocation=(), payment=()");
        resposta.setHeader("Content-Security-Policy", api ? CSP_API : CSP_TELAS);
        if (pedido.isSecure()) {
            resposta.setHeader("Strict-Transport-Security", "max-age=31536000");
        }
        if (!api) {
            cadeia.doFilter(pedido, resposta);
            return;
        }
        resposta.setHeader("Cache-Control", "no-store");
        String tipo = pedido.getContentType();
        boolean arquivo = tipo != null && tipo.toLowerCase().startsWith("multipart/");
        if (arquivo) {
            cadeia.doFilter(pedido, resposta);
            return;
        }
        if (pedido.getContentLengthLong() > maximoJson) {
            resposta.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
            resposta.setContentType("application/json");
            resposta.setCharacterEncoding(StandardCharsets.UTF_8.name());
            resposta.getWriter().write("{\"erros\":[\"O texto enviado é grande demais.\"]}");
            return;
        }
        // sem tamanho declarado (envio "em pedaços"): conta enquanto lê
        cadeia.doFilter(pedido.getContentLengthLong() < 0 ? new ComLimite(pedido, maximoJson) : pedido, resposta);
    }

    /** O mesmo pedido, mas a leitura do corpo para quando passa do limite. */
    private static final class ComLimite extends HttpServletRequestWrapper {
        private final long maximo;
        private ServletInputStream entrada;

        ComLimite(HttpServletRequest pedido, long maximo) {
            super(pedido);
            this.maximo = maximo;
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            if (entrada == null) entrada = new Contador(super.getInputStream(), maximo);
            return entrada;
        }
    }

    private static final class Contador extends ServletInputStream {
        private final ServletInputStream origem;
        private final long maximo;
        private long lidos;

        Contador(ServletInputStream origem, long maximo) {
            this.origem = origem;
            this.maximo = maximo;
        }

        private void contar(long n) throws CorpoGrandeException {
            lidos += n;
            if (lidos > maximo) throw new CorpoGrandeException();
        }

        @Override
        public int read() throws IOException {
            int b = origem.read();
            if (b >= 0) contar(1);
            return b;
        }

        @Override
        public int read(byte[] b, int inicio, int tamanho) throws IOException {
            int n = origem.read(b, inicio, tamanho);
            if (n > 0) contar(n);
            return n;
        }

        @Override
        public boolean isFinished() {
            return origem.isFinished();
        }

        @Override
        public boolean isReady() {
            return origem.isReady();
        }

        @Override
        public void setReadListener(ReadListener ouvinte) {
            origem.setReadListener(ouvinte);
        }
    }
}

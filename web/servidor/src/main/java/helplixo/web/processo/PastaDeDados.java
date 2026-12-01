package helplixo.web.processo;

import java.util.Optional;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * A pasta de dados no formato do Helplixo atual (folders.json, processes/*.json e as imagens).
 * SÓ LEITURA: nunca grava, move ou apaga nada nela.
 */
final class PastaDeDados {

    private final PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
    private final String base;

    PastaDeDados(String raiz) {
        this.base = raiz.endsWith("/") ? raiz.substring(0, raiz.length() - 1) : raiz;
    }

    String base() {
        return base;
    }

    PathMatchingResourcePatternResolver resolver() {
        return resolver;
    }

    /** Um arquivo da pasta (ex.: "anexos/tela.png"). Só caminhos relativos e sem "..": nada fora da pasta pode ser lido. */
    Optional<Resource> arquivo(String caminho) {
        if (caminho == null || caminho.isBlank()) return Optional.empty();
        String c = caminho.replace('\\', '/');
        if (c.startsWith("/") || c.contains("..") || c.contains(":")) return Optional.empty();
        Resource r = resolver.getResource(base + "/" + c);
        return r.exists() && r.isReadable() ? Optional.of(r) : Optional.empty();
    }
}

package helplixo.web.processo;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Repository;

/**
 * Lê pastas e processos no formato do Helplixo atual (folders.json + processes/*.json).
 * SÓ LEITURA: esta classe nunca grava, move ou apaga nada na pasta de dados.
 * A raiz vem de helplixo.dados.processos (classpath com a amostra, ou file: com uma cópia de teste).
 */
@Repository
public class ProcessoRepositorio {

    // Na memória: o que for criado ou editado pela web some ao desligar o servidor (decisão de 30/11/2026,
    // até concluir os testes). Os arquivos do Helplixo atual nunca são alterados.
    private final List<Pasta> pastas = new CopyOnWriteArrayList<>();
    private final List<Processo> processos = new CopyOnWriteArrayList<>();
    private final PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
    private final String base;

    public ProcessoRepositorio(ObjectMapper json, @Value("${helplixo.dados.processos}") String raiz) {
        this.base = raiz.endsWith("/") ? raiz.substring(0, raiz.length() - 1) : raiz;
        try {
            Resource arquivoPastas = resolver.getResource(base + "/folders.json");
            if (arquivoPastas.exists()) pastas.addAll(ler(json, arquivoPastas, new TypeReference<List<Pasta>>() {}));
            for (Resource r : resolver.getResources(base + "/processes/*.json")) {
                processos.add(ler(json, r, new TypeReference<Processo>() {}));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Não consegui ler os processos em " + base, e);
        }
    }

    private static <T> T ler(ObjectMapper json, Resource r, TypeReference<T> tipo) throws IOException {
        try (InputStream entrada = r.getInputStream()) {
            return json.readValue(entrada, tipo);
        }
    }

    /** Pastas que aparecem (não apagadas e visíveis). */
    public List<Pasta> pastas() {
        return pastas.stream().filter(Pasta::aparece).toList();
    }

    /** Processos que aparecem (não apagados nem arquivados). */
    public List<Processo> processos() {
        return processos.stream().filter(Processo::aparece).toList();
    }

    public Optional<Processo> porId(UUID id) {
        return processos().stream().filter(p -> p.id().equals(id)).findFirst();
    }

    /** Guarda o processo: troca o que tem o mesmo id, ou acrescenta se for novo. */
    public synchronized void salvar(Processo processo) {
        boolean existia = processos.stream().anyMatch(x -> x.id().equals(processo.id()));
        if (existia) processos.replaceAll(x -> x.id().equals(processo.id()) ? processo : x);
        else processos.add(processo);
    }

    public void adicionar(Pasta pasta) {
        pastas.add(pasta);
    }

    /**
     * Um arquivo da pasta de dados (as imagens dos processos, ex.: "anexos/tela.png").
     * Só caminhos relativos e sem "..": nada fora da pasta de dados pode ser lido.
     */
    public Optional<Resource> arquivo(String caminho) {
        if (caminho == null || caminho.isBlank()) return Optional.empty();
        String c = caminho.replace('\\', '/');
        if (c.startsWith("/") || c.contains("..") || c.contains(":")) return Optional.empty();
        Resource r = resolver.getResource(base + "/" + c);
        return r.exists() && r.isReadable() ? Optional.of(r) : Optional.empty();
    }

    public Optional<Pasta> pasta(UUID id) {
        return id == null ? Optional.empty() : pastas.stream().filter(p -> p.id().equals(id)).findFirst();
    }
}

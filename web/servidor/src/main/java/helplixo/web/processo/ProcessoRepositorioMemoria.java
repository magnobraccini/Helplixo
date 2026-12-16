package helplixo.web.processo;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Repository;

/**
 * Lê pastas e processos no formato do Helplixo atual (folders.json + processes/*.json) e guarda as mudanças na memória
 * (sem o perfil "banco"). Os arquivos do Helplixo atual nunca são alterados. Também alimenta a carga inicial do banco.
 * A raiz vem de helplixo.dados.processos (classpath com a amostra, ou file: com uma cópia de teste).
 */
@Repository
@Profile("!banco")
public class ProcessoRepositorioMemoria implements ProcessoRepositorio {

    private final List<Pasta> pastas = new CopyOnWriteArrayList<>();
    private final List<Processo> processos = new CopyOnWriteArrayList<>();
    private final PastaDeDados dados;

    public ProcessoRepositorioMemoria(ObjectMapper json, @Value("${helplixo.dados.processos}") String raiz) {
        this.dados = new PastaDeDados(raiz);
        try {
            Resource arquivoPastas = dados.resolver().getResource(dados.base() + "/folders.json");
            if (arquivoPastas.exists()) pastas.addAll(ler(json, arquivoPastas, new TypeReference<List<Pasta>>() {}));
            for (Resource r : dados.resolver().getResources(dados.base() + "/processes/*.json")) {
                processos.add(lerProcesso(json, r));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Não consegui ler os processos em " + dados.base(), e);
        }
    }

    private static <T> T ler(ObjectMapper json, Resource r, TypeReference<T> tipo) throws IOException {
        try (InputStream entrada = r.getInputStream()) {
            return json.readValue(entrada, tipo);
        }
    }

    /**
     * Um processes/{id}.json do Helplixo desktop. Os processos feitos no editor rico (0.5.0) guardam o texto só em
     * "stepsHtml": quando não há blocos, esse texto vira blocos (HtmlEmBlocos), para nada se perder.
     */
    static Processo lerProcesso(ObjectMapper json, Resource r) throws IOException {
        Processo p = ler(json, r, new TypeReference<Processo>() {});
        if (!p.conteudo().isEmpty()) return p;
        com.fasterxml.jackson.databind.JsonNode html;
        try (InputStream entrada = r.getInputStream()) {
            html = json.readTree(entrada).get("stepsHtml");
        }
        if (html == null || !html.isTextual() || html.asText().isBlank()) return p;
        return new Processo(p.id(), p.pasta(), p.titulo(), p.descricao(), p.objetivo(), p.preRequisitos(), p.responsavel(), p.categoria(),
                p.tags(), p.passos(), HtmlEmBlocos.converter(p.id(), html.asText()), p.observacoes(), p.links(), p.criadoEm(),
                p.atualizadoEm(), p.arquivado(), p.apagado());
    }

    /** Todas as pastas, até as apagadas e escondidas (para a carga inicial do banco). */
    public List<Pasta> todasAsPastas() {
        return List.copyOf(pastas);
    }

    /** Todos os processos, até os apagados e arquivados (para a carga inicial do banco). */
    public List<Processo> todosOsProcessos() {
        return List.copyOf(processos);
    }

    @Override
    public List<Pasta> pastas() {
        return pastas.stream().filter(Pasta::aparece).toList();
    }

    @Override
    public List<Processo> processos() {
        return processos.stream().filter(Processo::aparece).toList();
    }

    @Override
    public Optional<Processo> porId(UUID id) {
        return processos().stream().filter(p -> p.id().equals(id)).findFirst();
    }

    @Override
    public synchronized void salvar(Processo processo) {
        boolean existia = processos.stream().anyMatch(x -> x.id().equals(processo.id()));
        if (existia) processos.replaceAll(x -> x.id().equals(processo.id()) ? processo : x);
        else processos.add(processo);
    }

    @Override
    public void adicionar(Pasta pasta) {
        pastas.add(pasta);
    }

    @Override
    public Optional<Resource> arquivo(String caminho) {
        return dados.arquivo(caminho);
    }

    @Override
    public Optional<Pasta> pasta(UUID id) {
        return id == null ? Optional.empty() : pastas.stream().filter(p -> p.id().equals(id)).findFirst();
    }
}

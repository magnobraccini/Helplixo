package helplixo.web.calendario;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Repository;

/** Marcações na memória, a partir dos dados de teste (sem o perfil "banco"). Também alimenta a carga inicial do banco. */
@Repository
@Profile("!banco")
public class MarcacaoRepositorioMemoria implements MarcacaoRepositorio {

    private final List<Marcacao> marcacoes = new CopyOnWriteArrayList<>();
    private final AtomicInteger sequencia = new AtomicInteger();

    public MarcacaoRepositorioMemoria(ObjectMapper json, @Value("${helplixo.dados.marcacoes}") Resource arquivo) {
        try (InputStream entrada = arquivo.getInputStream()) {
            marcacoes.addAll(json.readValue(entrada, new TypeReference<List<Marcacao>>() {}));
        } catch (IOException e) {
            throw new UncheckedIOException("Não consegui ler os dados de teste do calendário: " + arquivo, e);
        }
    }

    @Override
    public List<Marcacao> todas() {
        return List.copyOf(marcacoes);
    }

    @Override
    public String novoId() {
        return "ev-" + sequencia.incrementAndGet();
    }

    @Override
    public void adicionar(Marcacao m) {
        marcacoes.add(m);
    }

    @Override
    public void remover(String id) {
        marcacoes.removeIf(x -> x.id().equals(id));
    }
}

package helplixo.web.contato;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Repository;

/** Contatos na memória, a partir dos dados de teste (sem o perfil "banco"). Também alimenta a carga inicial do banco. */
@Repository
@Profile("!banco")
public class ContatoRepositorioMemoria implements ContatoRepositorio {

    private record Arquivo(List<Interno> internos, List<Externo> externos) {}

    private final List<Interno> internos = new CopyOnWriteArrayList<>();
    private final List<Externo> externos = new CopyOnWriteArrayList<>();

    public ContatoRepositorioMemoria(ObjectMapper json, @Value("${helplixo.dados.contatos}") Resource arquivo) {
        try (InputStream entrada = arquivo.getInputStream()) {
            Arquivo a = json.readValue(entrada, Arquivo.class);
            if (a.internos() != null) internos.addAll(a.internos());
            if (a.externos() != null) externos.addAll(a.externos());
        } catch (IOException e) {
            throw new UncheckedIOException("Não consegui ler os dados de teste dos contatos: " + arquivo, e);
        }
    }

    @Override
    public List<Interno> internos() {
        return List.copyOf(internos);
    }

    @Override
    public List<Externo> externos() {
        return List.copyOf(externos);
    }

    @Override
    public void adicionar(Interno c) {
        internos.add(c);
    }

    @Override
    public void adicionar(Externo c) {
        externos.add(c);
    }
}

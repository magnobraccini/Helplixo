package helplixo.web.edicao;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

/** Chaves de edição na memória (sem o perfil "banco"): somem ao desligar o servidor. */
@Repository
@Profile("!banco")
public class ChaveEdicaoRepositorioMemoria implements ChaveEdicaoRepositorio {

    private final Map<String, Instant> chaves = new ConcurrentHashMap<>();

    @Override
    public void guardar(String chave, Instant validaAte) {
        chaves.put(chave, validaAte);
    }

    @Override
    public Optional<Instant> validaAte(String chave) {
        return Optional.ofNullable(chaves.get(chave));
    }

    @Override
    public void remover(String chave) {
        chaves.remove(chave);
    }
}

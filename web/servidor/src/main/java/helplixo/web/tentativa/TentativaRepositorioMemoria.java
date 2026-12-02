package helplixo.web.tentativa;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

/** Tentativas na memória (sem o perfil "banco"): somem ao desligar o servidor. */
@Repository
@Profile("!banco")
public class TentativaRepositorioMemoria implements TentativaRepositorio {

    private record Chave(Tipo tipo, String quem) {}

    private final Map<Chave, Tentativas> tentativas = new ConcurrentHashMap<>();

    @Override
    public Tentativas de(Tipo tipo, String quem) {
        return tentativas.getOrDefault(new Chave(tipo, quem), Tentativas.NENHUMA);
    }

    @Override
    public void guardar(Tipo tipo, String quem, Tentativas t) {
        tentativas.put(new Chave(tipo, quem), t);
    }

    @Override
    public void limpar(Tipo tipo, String quem) {
        tentativas.remove(new Chave(tipo, quem));
    }
}

package helplixo.web.chamado;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

/** Resultados do prazo na memória (sem o perfil "banco"). */
@Repository
@Profile("!banco")
public class ResultadoPrazoRepositorioMemoria implements ResultadoPrazoRepositorio {

    private final Map<String, ResultadoPrazo> resultados = new ConcurrentHashMap<>();

    @Override
    public List<ResultadoPrazo> todos() {
        return List.copyOf(resultados.values());
    }

    @Override
    public void gravar(ResultadoPrazo resultado) {
        resultados.put(resultado.numero(), resultado);
    }

    @Override
    public void apagar(String numero) {
        resultados.remove(numero);
    }
}

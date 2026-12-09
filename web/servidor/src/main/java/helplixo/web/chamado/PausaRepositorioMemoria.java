package helplixo.web.chamado;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

/** Pausas na memória (sem o perfil "banco"). */
@Repository
@Profile("!banco")
public class PausaRepositorioMemoria implements PausaRepositorio {

    private final List<Pausa> pausas = new CopyOnWriteArrayList<>();

    @Override
    public List<Pausa> todas() {
        return List.copyOf(pausas);
    }

    @Override
    public List<Pausa> doChamado(String numero) {
        return pausas.stream().filter(p -> p.numero().equals(numero)).toList();
    }

    @Override
    public synchronized void abrir(Pausa pausa) {
        pausas.add(pausa);
    }

    @Override
    public synchronized void fechar(String numero, LocalDateTime fim, String quemRetomou) {
        pausas.replaceAll(p -> p.numero().equals(numero) && p.aberta() ? new Pausa(numero, p.inicio(), fim, p.motivo(), p.quem(), quemRetomou) : p);
    }
}

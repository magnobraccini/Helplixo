package helplixo.web.trilha;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

/** Trilha na memória (sem o perfil "banco"): some ao desligar o servidor. */
@Repository
@Profile("!banco")
public class EventoRepositorioMemoria implements EventoRepositorio {

    private final List<Evento> eventos = new CopyOnWriteArrayList<>();
    private final AtomicLong proximo = new AtomicLong();

    @Override
    public void guardar(Evento e) {
        eventos.add(new Evento(proximo.incrementAndGet(), e.em(), e.quem(), e.cargo(), e.tipo(), e.acao(), e.objeto(), e.detalhe()));
    }

    @Override
    public List<Evento> buscar(String tipo, String texto, Long antesDe, int limite) {
        String t = texto == null ? "" : texto.toLowerCase(Locale.ROOT);
        return eventos.stream()
                .filter(e -> tipo == null || tipo.equals(e.tipo()))
                .filter(e -> antesDe == null || e.id() < antesDe)
                .filter(e -> t.isEmpty() || Stream.of(e.quem(), e.acao(), e.objeto(), e.detalhe())
                        .anyMatch(s -> s != null && s.toLowerCase(Locale.ROOT).contains(t)))
                .sorted(Comparator.comparingLong(Evento::id).reversed())
                .limit(limite)
                .toList();
    }
}

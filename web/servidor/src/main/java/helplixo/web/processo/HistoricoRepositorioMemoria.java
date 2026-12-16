package helplixo.web.processo;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

/** Histórico na memória (sem o perfil "banco"): some quando o servidor reinicia. */
@Repository
@Profile("!banco")
public class HistoricoRepositorioMemoria implements HistoricoRepositorio {

    private final Map<String, Map<UUID, LocalDateTime>> porPessoa = new ConcurrentHashMap<>();

    @Override
    public synchronized void registrar(String login, UUID processo, LocalDateTime em) {
        Map<UUID, LocalDateTime> meus = porPessoa.computeIfAbsent(login, l -> new ConcurrentHashMap<>());
        meus.put(processo, em);
        List<Aberto> ordem = ordenados(meus);
        for (int i = GUARDADOS; i < ordem.size(); i++) meus.remove(ordem.get(i).processo());
    }

    @Override
    public List<Aberto> recentes(String login, int limite) {
        List<Aberto> ordem = ordenados(porPessoa.getOrDefault(login, Map.of()));
        return List.copyOf(ordem.subList(0, Math.min(limite, ordem.size())));
    }

    private static List<Aberto> ordenados(Map<UUID, LocalDateTime> meus) {
        List<Aberto> lista = new ArrayList<>();
        meus.forEach((p, em) -> lista.add(new Aberto(p, em)));
        lista.sort(Comparator.comparing(Aberto::em).reversed());
        return lista;
    }
}

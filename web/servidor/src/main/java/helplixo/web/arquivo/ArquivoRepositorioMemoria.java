package helplixo.web.arquivo;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

/** Arquivos na memória (sem o perfil "banco"): somem ao desligar o servidor. */
@Repository
@Profile("!banco")
public class ArquivoRepositorioMemoria implements ArquivoRepositorio {

    private final List<Arquivo> fichas = new CopyOnWriteArrayList<>();
    private final Map<UUID, byte[]> conteudos = new ConcurrentHashMap<>();

    @Override
    public List<Arquivo> doDono(String dono, String donoId) {
        return fichas.stream().filter(a -> a.dono().equals(dono) && a.donoId().equals(donoId)).toList();
    }

    @Override
    public Optional<Arquivo> porId(String dono, String donoId, UUID id) {
        return doDono(dono, donoId).stream().filter(a -> a.id().equals(id)).findFirst();
    }

    @Override
    public byte[] conteudo(UUID id) {
        return conteudos.get(id);
    }

    @Override
    public void guardar(Arquivo ficha, byte[] conteudo) {
        fichas.add(ficha);
        conteudos.put(ficha.id(), conteudo);
    }

    @Override
    public void apagar(UUID id) {
        fichas.removeIf(a -> a.id().equals(id));
        conteudos.remove(id);
    }
}

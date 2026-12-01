package helplixo.web.processo;

import helplixo.web.processo.ProcessoEdicaoServico.Anexo;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

/** Anexos na memória (sem o perfil "banco"): somem ao desligar o servidor. */
@Repository
@Profile("!banco")
public class AnexoRepositorioMemoria implements AnexoRepositorio {

    private final List<Anexo> anexos = new CopyOnWriteArrayList<>();
    private final Map<UUID, byte[]> conteudos = new ConcurrentHashMap<>();

    @Override
    public List<Anexo> anexosDe(UUID processo) {
        return anexos.stream().filter(a -> a.processo().equals(processo)).toList();
    }

    @Override
    public Optional<Anexo> anexo(UUID processo, UUID id) {
        return anexos.stream().filter(a -> a.processo().equals(processo) && a.id().equals(id)).findFirst();
    }

    @Override
    public byte[] conteudo(UUID anexo) {
        return conteudos.get(anexo);
    }

    @Override
    public void guardar(Anexo ficha, byte[] conteudo) {
        anexos.add(ficha);
        conteudos.put(ficha.id(), conteudo);
    }
}

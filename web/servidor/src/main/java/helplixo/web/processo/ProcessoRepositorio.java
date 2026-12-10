package helplixo.web.processo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.core.io.Resource;

/**
 * Onde pastas e processos ficam guardados.
 * Versões: ProcessoRepositorioMemoria (testes; lê o formato do Helplixo atual) e ProcessoRepositorioBanco (perfil "banco").
 */
public interface ProcessoRepositorio {

    /** Pastas que aparecem (não apagadas e visíveis). */
    List<Pasta> pastas();

    /** Processos que aparecem (não apagados nem arquivados). */
    List<Processo> processos();

    Optional<Processo> porId(UUID id);

    /** Guarda o processo: troca o que tem o mesmo id, ou acrescenta se for novo. */
    void salvar(Processo processo);

    void adicionar(Pasta pasta);

    /** Qualquer pasta com este id, mesmo escondida. */
    Optional<Pasta> pasta(UUID id);

    /** Um arquivo da pasta de dados (as imagens dos processos). Só caminhos relativos e sem "..". */
    Optional<Resource> arquivo(String caminho);
}

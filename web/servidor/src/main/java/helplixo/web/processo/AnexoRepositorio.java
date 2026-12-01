package helplixo.web.processo;

import helplixo.web.processo.ProcessoEdicaoServico.Anexo;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Onde os anexos dos processos ficam: a ficha (nome, tipo, tamanho, hash) e o conteúdo.
 * Versões: AnexoRepositorioMemoria (testes) e AnexoRepositorioBanco (perfil "banco": ficha no banco, arquivo numa pasta local).
 */
public interface AnexoRepositorio {

    List<Anexo> anexosDe(UUID processo);

    Optional<Anexo> anexo(UUID processo, UUID id);

    /** O conteúdo do anexo, ou null se não existir. */
    byte[] conteudo(UUID anexo);

    void guardar(Anexo ficha, byte[] conteudo);
}

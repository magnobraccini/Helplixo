package helplixo.web.arquivo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Onde ficam os arquivos dos chamados e das máquinas: a ficha e o conteúdo.
 * Versões: ArquivoRepositorioMemoria (testes) e ArquivoRepositorioBanco (perfil "banco").
 */
public interface ArquivoRepositorio {

    /** Os arquivos do dono, do mais antigo para o mais novo. */
    List<Arquivo> doDono(String dono, String donoId);

    Optional<Arquivo> porId(String dono, String donoId, UUID id);

    /** O conteúdo do arquivo, ou null se não existir. */
    byte[] conteudo(UUID id);

    void guardar(Arquivo ficha, byte[] conteudo);

    void apagar(UUID id);
}

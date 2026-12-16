package helplixo.web.processo;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * O histórico de processos de cada pessoa (pelo login): o que ela abriu e quando, do mais recente para o mais antigo.
 * Versões: HistoricoRepositorioMemoria (testes) e HistoricoRepositorioBanco (perfil "banco": tabela processo_aberto).
 */
public interface HistoricoRepositorio {

    /** Quantos processos ficam guardados por pessoa (os mais antigos saem). */
    int GUARDADOS = 20;

    record Aberto(UUID processo, LocalDateTime em) {}

    /** Registra que a pessoa abriu o processo agora (se já estava na lista, só atualiza a hora). */
    void registrar(String login, UUID processo, LocalDateTime em);

    /** Os últimos processos abertos pela pessoa, do mais recente para o mais antigo. */
    List<Aberto> recentes(String login, int limite);
}

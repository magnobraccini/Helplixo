package helplixo.web.calendario;

import java.util.List;

/**
 * As marcações lançadas no calendário (as automáticas, como feriados, não ficam guardadas: são calculadas).
 * Versões: MarcacaoRepositorioMemoria (testes) e MarcacaoRepositorioBanco (perfil "banco").
 */
public interface MarcacaoRepositorio {

    List<Marcacao> todas();

    /** Um id novo ("ev-1", "ev-2"...), que nunca se repete. */
    String novoId();

    void adicionar(Marcacao m);

    void remover(String id);
}

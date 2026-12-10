package helplixo.web.chamado;

import java.time.LocalDateTime;
import java.util.List;

/** Pausas do prazo dos chamados. No máximo uma aberta por chamado. */
public interface PausaRepositorio {

    /** Todas as pausas (para a lista de chamados, que calcula vários prazos de uma vez). */
    List<Pausa> todas();

    List<Pausa> doChamado(String numero);

    void abrir(Pausa pausa);

    /** Fecha a pausa aberta do chamado, se houver. */
    void fechar(String numero, LocalDateTime fim, String quemRetomou);
}

package helplixo.web.trilha;

import java.util.List;

/** Onde a trilha fica guardada. Só acrescenta e lê: não existe alterar nem apagar. */
public interface EventoRepositorio {

    /** Guarda o evento (o id recebido é ignorado; quem guarda dá o próximo). */
    void guardar(Evento evento);

    /**
     * Os mais novos primeiro. tipo e texto são filtros opcionais (texto procura em quem, ação, objeto e detalhe,
     * sem ligar para maiúsculas); antesDe pula para os eventos de id menor (próxima página).
     */
    List<Evento> buscar(String tipo, String texto, Long antesDe, int limite);
}

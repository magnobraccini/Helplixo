package helplixo.web.chamado;

import java.util.List;

/** Resultado do prazo dos chamados fechados: um por chamado; reabrir apaga. */
public interface ResultadoPrazoRepositorio {

    List<ResultadoPrazo> todos();

    /** Grava ou substitui o resultado do chamado. */
    void gravar(ResultadoPrazo resultado);

    void apagar(String numero);
}

package helplixo.web.chamado;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Onde os chamados ficam guardados. Duas versões com o mesmo "balcão":
 * ChamadoRepositorioMemoria (testes) e ChamadoRepositorioBanco (perfil "banco", PostgreSQL).
 */
public interface ChamadoRepositorio {

    /** Chamados abertos em [de, ate), do mais novo para o mais antigo; status null = todos. */
    List<Chamado> buscar(LocalDateTime de, LocalDateTime ate, StatusChamado status);

    Optional<Chamado> porNumero(String numero);

    /** Todos os chamados de uma máquina, do mais novo para o mais antigo. */
    List<Chamado> daMaquina(String nSemin);

    /** O número do próximo chamado: o maior número guardado mais 1. */
    String proximoNumero();

    /** Guarda um chamado novo com o próximo número (o número nunca se repete, mesmo com dois registros ao mesmo tempo). */
    Chamado adicionar(Function<String, Chamado> criarComNumero);

    /** Guarda o chamado (troca o que tem o mesmo número). */
    void salvar(Chamado chamado);

    /**
     * Faz a ação com o chamado "trancado": dois pedidos no mesmo chamado (clique duplo, dois técnicos ao mesmo tempo)
     * esperam um pelo outro. Quem chega depois relê o chamado já atualizado, então ninguém apaga a anotação do outro.
     * Os anexos das máquinas usam a mesma trava com a chave "maquina:Nº Semin" (não se confunde com número de chamado).
     */
    <T> T comTrava(String numero, Supplier<T> acao);
}

package helplixo.web.chamado;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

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
}

package helplixo.web.inventario;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Onde as máquinas, as movimentações e o histórico de cadastro ficam guardados.
 * Versões: MaquinaRepositorioMemoria (testes) e MaquinaRepositorioBanco (perfil "banco").
 */
public interface MaquinaRepositorio {

    /** Todas, em ordem de Nº Semin. */
    List<Maquina> todas();

    /** Busca pelo Nº Semin sem diferenciar maiúsculas (ic21 = IC21). */
    Optional<Maquina> porNSemin(String nSemin);

    Optional<Maquina> porPatrimonio(String patrimonio);

    /** Guarda a máquina: troca a que tem o mesmo Nº Semin, ou acrescenta se for nova. */
    void salvar(Maquina maquina);

    /** Movimentações em [de, ate), da mais nova para a mais antiga. */
    List<Movimentacao> movimentacoesEntre(LocalDateTime de, LocalDateTime ate);

    void registrar(Movimentacao m);

    void registrar(RegistroCadastro r);

    List<Movimentacao> movimentacoesDe(String nSemin);

    List<RegistroCadastro> registrosDe(String nSemin);
}

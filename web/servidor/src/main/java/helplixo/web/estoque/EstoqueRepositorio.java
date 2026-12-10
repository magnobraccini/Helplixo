package helplixo.web.estoque;

import helplixo.web.estoque.Estoque.Deposito;
import helplixo.web.estoque.Estoque.Entrada;
import helplixo.web.estoque.Estoque.Item;
import helplixo.web.estoque.Estoque.Movimento;
import helplixo.web.estoque.Estoque.Saldo;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Onde o estoque fica: na memória (testes, sem perfil) ou no PostgreSQL (perfil "banco").
 * O saldo é gravado junto com o movimento que o mudou (registrar), sempre dentro da trava do estoque.
 */
public interface EstoqueRepositorio {

    List<Item> itens();

    Optional<Item> item(String codigo);

    /** Grava o item (novo ou alterado), com a lista de modelos compatíveis. */
    void salvar(Item item);

    List<Deposito> depositos();

    List<Saldo> saldos();

    Optional<Saldo> saldo(String codigo, String deposito);

    /** Grava só o mínimo (o resto do saldo muda só por movimento). */
    void salvarMinimo(Saldo saldo);

    /** Grava a entrada e devolve o id dela. */
    long guardar(Entrada entrada);

    Optional<Entrada> entrada(long id);

    /** Grava o movimento e o saldo que ele produziu. Devolve o movimento com o id. */
    Movimento registrar(Movimento movimento, Saldo novoSaldo);

    Optional<Movimento> movimento(long id);

    /** O movimento que estornou este, se houver. */
    Optional<Movimento> estornoDe(long id);

    /** Movimentos de um item, do mais novo ao mais antigo. */
    List<Movimento> movimentosDoItem(String codigo, int limite);

    /** Movimentos no período (de ≤ quando < ate), do mais novo ao mais antigo. */
    List<Movimento> movimentos(LocalDateTime de, LocalDateTime ate);

    /** Entradas com valor de um item (para o histórico de preços), da mais nova à mais antiga. */
    List<Movimento> entradasComValor(String codigo);

    /**
     * Uma só gravação de estoque por vez (no banco, pg_advisory_xact_lock): dois técnicos tirando o último item
     * não deixam o saldo negativo. Precisa rodar dentro de uma transação (Transacao) no perfil "banco".
     */
    <T> T comTrava(Supplier<T> acao);
}

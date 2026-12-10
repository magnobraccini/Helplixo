package helplixo.web.estoque;

import com.fasterxml.jackson.databind.ObjectMapper;
import helplixo.web.estoque.Estoque.Deposito;
import helplixo.web.estoque.Estoque.Entrada;
import helplixo.web.estoque.Estoque.Item;
import helplixo.web.estoque.Estoque.Movimento;
import helplixo.web.estoque.Estoque.Saldo;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Repository;

/** Estoque na memória (sem o perfil "banco"): começa com os itens de exemplo e volta a eles ao reiniciar. */
@Repository
@Profile("!banco")
public class EstoqueRepositorioMemoria implements EstoqueRepositorio {

    private final Map<String, Item> itens = new LinkedHashMap<>();
    private final List<Deposito> depositos = new ArrayList<>(List.of(new Deposito(ExemploEstoque.DEPOSITO_DA_TI, "Informática", true)));
    private final Map<String, Saldo> saldos = new LinkedHashMap<>();
    private final List<Entrada> entradas = new ArrayList<>();
    private final List<Movimento> movimentos = new ArrayList<>();

    public EstoqueRepositorioMemoria(ObjectMapper json, @Value("${helplixo.dados.estoque}") Resource arquivo) {
        ExemploEstoque.carregar(json, arquivo, this);
    }

    private static String chave(String codigo, String deposito) {
        return codigo + "\u0000" + deposito;
    }

    @Override
    public synchronized List<Item> itens() {
        return itens.values().stream().sorted(Comparator.comparing(Item::nome, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    @Override
    public synchronized Optional<Item> item(String codigo) {
        return Optional.ofNullable(itens.get(codigo));
    }

    @Override
    public synchronized void salvar(Item item) {
        itens.put(item.codigo(), item);
    }

    @Override
    public synchronized List<Deposito> depositos() {
        return List.copyOf(depositos);
    }

    @Override
    public synchronized List<Saldo> saldos() {
        return List.copyOf(saldos.values());
    }

    @Override
    public synchronized Optional<Saldo> saldo(String codigo, String deposito) {
        return Optional.ofNullable(saldos.get(chave(codigo, deposito)));
    }

    @Override
    public synchronized void salvarMinimo(Saldo saldo) {
        Saldo atual = saldos.getOrDefault(chave(saldo.codigo(), saldo.deposito()), Saldo.vazio(saldo.codigo(), saldo.deposito()));
        saldos.put(chave(saldo.codigo(), saldo.deposito()), atual.comMinimo(saldo.minimo()));
    }

    @Override
    public synchronized long guardar(Entrada e) {
        long id = entradas.size() + 1;
        entradas.add(new Entrada(id, e.dia(), e.origem(), e.fornecedor(), e.notaFiscal(), e.processo(), e.contrato(), e.quem(), e.registradaEm()));
        return id;
    }

    @Override
    public synchronized Optional<Entrada> entrada(long id) {
        return entradas.stream().filter(e -> e.id() == id).findFirst();
    }

    @Override
    public synchronized Movimento registrar(Movimento m, Saldo novoSaldo) {
        Movimento gravado = new Movimento(movimentos.size() + 1, m.quando(), m.tipo(), m.codigo(), m.deposito(), m.quantidade(),
                m.valorUnitario(), m.entradaId(), m.outroDeposito(), m.chamado(), m.nSemin(), m.estornoDe(), m.motivo(), m.quem(), m.cargo());
        movimentos.add(gravado);
        saldos.put(chave(novoSaldo.codigo(), novoSaldo.deposito()), novoSaldo);
        return gravado;
    }

    @Override
    public synchronized Optional<Movimento> movimento(long id) {
        return movimentos.stream().filter(m -> m.id() == id).findFirst();
    }

    @Override
    public synchronized Optional<Movimento> estornoDe(long id) {
        return movimentos.stream().filter(m -> m.estornoDe() != null && m.estornoDe() == id).findFirst();
    }

    @Override
    public synchronized List<Movimento> movimentosDoItem(String codigo, int limite) {
        return movimentos.stream().filter(m -> m.codigo().equals(codigo))
                .sorted(Comparator.comparingLong(Movimento::id).reversed()).limit(limite).toList();
    }

    @Override
    public synchronized List<Movimento> movimentos(LocalDateTime de, LocalDateTime ate) {
        return movimentos.stream().filter(m -> !m.quando().isBefore(de) && m.quando().isBefore(ate))
                .sorted(Comparator.comparing(Movimento::quando).thenComparingLong(Movimento::id).reversed()).toList();
    }

    @Override
    public synchronized List<Movimento> entradasComValor(String codigo) {
        return movimentos.stream().filter(m -> m.codigo().equals(codigo) && m.valorUnitario() != null && m.quantidade() > 0
                        && (m.tipo().equals(Estoque.ENTRADA) || m.tipo().equals(Estoque.SALDO_INICIAL)))
                .sorted(Comparator.comparingLong(Movimento::id).reversed()).toList();
    }

    @Override
    public synchronized <T> T comTrava(Supplier<T> acao) {
        return acao.get();
    }
}

package helplixo.web.estoque;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Os registros do Estoque (tabelas estoque_* da migração V10).
 * O que se conta em unidades fica aqui; o que tem Nº Semin e patrimônio continua no Inventário.
 */
public final class Estoque {

    private Estoque() {}

    // ---------- listas fixas ----------

    public static final List<String> CATEGORIAS = List.of("Impressão", "Periféricos", "Peças", "Cabos e rede", "Limpeza", "Outros");
    public static final List<String> UNIDADES = List.of("un.", "cx.", "pct.", "m", "rolo");

    public static final String SALDO_INICIAL = "Saldo inicial";
    public static final String ENTRADA = "Entrada";
    public static final String ENTRADA_CONTRATO = "Entrada por contrato";
    public static final String SAIDA = "Saída";
    public static final String SAIDA_CHAMADO = "Saída para chamado";
    public static final String PERDA = "Perda ou avaria";
    public static final String DEVOLUCAO = "Devolução";
    public static final String TRANSFERENCIA = "Transferência";
    public static final String ESTORNO = "Estorno";

    public static final List<String> TIPOS = List.of(SALDO_INICIAL, ENTRADA, ENTRADA_CONTRATO, SAIDA, SAIDA_CHAMADO, PERDA, DEVOLUCAO,
            TRANSFERENCIA, ESTORNO);
    /** Os tipos que a tela oferece em "Dar saída". */
    public static final List<String> TIPOS_SAIDA = List.of(SAIDA_CHAMADO, SAIDA, PERDA);

    // ---------- registros ----------

    /** Um item do catálogo comum. O código nunca muda; item com movimento não se apaga, só fica inativo. */
    public record Item(String codigo, String nome, String categoria, String unidade, List<String> compativeis, boolean ativo,
                       LocalDateTime criadoEm, String criadoPor) {
        public Item {
            compativeis = compativeis == null ? List.of() : List.copyOf(compativeis);
        }

        Item com(String novoNome, String novaCategoria, String novaUnidade, List<String> novosCompativeis, boolean novoAtivo) {
            return new Item(codigo, novoNome, novaCategoria, novaUnidade, novosCompativeis, novoAtivo, criadoEm, criadoPor);
        }
    }

    /** Lugar onde o estoque fica guardado. Pertence a um setor; só o setor dono movimenta. */
    public record Deposito(String nome, String setor, boolean ativo) {}

    /** Quantidade de um item num depósito. custoMedio = custo médio ponderado, em reais por unidade. */
    public record Saldo(String codigo, String deposito, int quantidade, int minimo, BigDecimal custoMedio) {

        static Saldo vazio(String codigo, String deposito) {
            return new Saldo(codigo, deposito, 0, 0, BigDecimal.ZERO);
        }

        Saldo com(int novaQuantidade, BigDecimal novoCusto) {
            return new Saldo(codigo, deposito, novaQuantidade, minimo, novoCusto);
        }

        Saldo comMinimo(int novoMinimo) {
            return new Saldo(codigo, deposito, quantidade, novoMinimo, custoMedio);
        }
    }

    /**
     * Um movimento. quantidade tem sinal: + entrou no depósito, − saiu.
     * valorUnitario: na entrada, o preço pago; na saída, o custo médio da hora (para saber quanto custou cada chamado).
     * outroDeposito: na transferência, de onde veio (+) ou para onde foi (−). estornoDe: o movimento que este desfaz.
     */
    public record Movimento(long id, LocalDateTime quando, String tipo, String codigo, String deposito, int quantidade,
                            BigDecimal valorUnitario, Long entradaId, String outroDeposito, String chamado, String nSemin,
                            Long estornoDe, String motivo, String quem, String cargo) {}

    /** Cabeçalho de uma entrada: origem "nota" (compra) ou "contrato" (reserva do contrato, sem nota nem valor). */
    public record Entrada(long id, LocalDate dia, String origem, String fornecedor, String notaFiscal, String processo, String contrato,
                          String quem, LocalDateTime registradaEm) {}
}

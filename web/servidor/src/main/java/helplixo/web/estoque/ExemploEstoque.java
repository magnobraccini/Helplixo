package helplixo.web.estoque;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import helplixo.web.estoque.Estoque.Item;
import helplixo.web.estoque.Estoque.Movimento;
import helplixo.web.estoque.Estoque.Saldo;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.core.io.Resource;

/**
 * Itens de exemplo (dados-teste/estoque.json) para a memória e para a primeira subida do banco.
 * Cada saldo entra como movimento "Saldo inicial" no Depósito da TI, do mesmo jeito que a cópia do sistema atual vai entrar.
 */
public final class ExemploEstoque {

    public static final String DEPOSITO_DA_TI = "Depósito da TI";
    static final LocalDateTime QUANDO = LocalDateTime.of(2026, 12, 1, 8, 0);

    private ExemploEstoque() {}

    public static void carregar(ObjectMapper json, Resource arquivo, EstoqueRepositorio repositorio) {
        JsonNode raiz;
        try (InputStream entrada = arquivo.getInputStream()) {
            raiz = json.readTree(entrada);
        } catch (IOException e) {
            throw new UncheckedIOException("Não consegui ler os itens de exemplo do estoque: " + arquivo, e);
        }
        for (JsonNode n : raiz.path("itens")) {
            List<String> compativeis = new ArrayList<>();
            n.path("compativeis").forEach(m -> compativeis.add(m.asText()));
            String codigo = n.path("codigo").asText();
            repositorio.salvar(new Item(codigo, n.path("nome").asText(), n.path("categoria").asText(), n.path("unidade").asText(),
                    compativeis, true, QUANDO, "carga de exemplo"));
            int quantidade = n.path("quantidade").asInt();
            BigDecimal valor = new BigDecimal(n.path("valor").asText("0"));
            Saldo saldo = new Saldo(codigo, DEPOSITO_DA_TI, quantidade, n.path("minimo").asInt(), valor);
            if (quantidade > 0) {
                repositorio.registrar(new Movimento(0, QUANDO, Estoque.SALDO_INICIAL, codigo, DEPOSITO_DA_TI, quantidade, valor, null, null,
                        null, null, null, "Exemplo", "carga de exemplo", null), saldo);
            } else {
                repositorio.salvarMinimo(saldo);
            }
        }
    }
}

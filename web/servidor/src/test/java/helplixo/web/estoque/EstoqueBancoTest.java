package helplixo.web.estoque;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import helplixo.web.RegraVioladaException;
import helplixo.web.chamado.ChamadoRepositorio;
import helplixo.web.chamado.ChamadoServico;
import helplixo.web.chamado.StatusChamado;
import helplixo.web.estoque.Estoque.Item;
import java.math.BigDecimal;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/**
 * Estoque no PostgreSQL de teste (banco SEPARADO helplixo_teste, como o BancoIntegracaoTest).
 * Pulado quando o banco não está disponível (Docker desligado ou sem HELPLIXO_BANCO_SENHA).
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:54322/helplixo_teste",
        "spring.flyway.clean-disabled=false",
        "helplixo.login.senha-inicial=senha-do-teste-unitario",
        "helplixo.anexos.pasta=${java.io.tmpdir}/helplixo-anexos-teste"})
@ActiveProfiles("banco")
@EnabledIf("bancoDisponivel")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD) // cada teste começa do banco limpo
class EstoqueBancoTest {

    static boolean bancoDisponivel() {
        String senha = System.getenv("HELPLIXO_BANCO_SENHA");
        if (senha == null || senha.isBlank()) return false;
        try (var conexao = DriverManager.getConnection("jdbc:postgresql://127.0.0.1:54322/helplixo_teste", "helplixo", senha)) {
            return conexao.isValid(2);
        } catch (Exception e) {
            return false;
        }
    }

    @TestConfiguration
    static class ComecaDoZero {
        @Bean
        FlywayMigrationStrategy limparEMigrar() {
            return flyway -> {
                flyway.clean();
                flyway.migrate();
            };
        }
    }

    @Autowired
    EstoqueServico estoque;
    @Autowired
    EstoqueRepositorio repositorio;
    @Autowired
    ChamadoRepositorio chamados;
    @Autowired
    JdbcClient sql;
    @Autowired
    ChamadoServico chamadoServico;
    @Autowired
    ImportacaoEstoque importacao;

    /** A cópia do sistema atual no banco: tudo numa transação; a segunda vez é recusada e não grava nada. */
    @Test
    void importacaoGravaNoBancoUmaVezSo() throws Exception {
        byte[] planilha = new org.springframework.core.io.ClassPathResource("estoque/planilha-exemplo.csv").getContentAsByteArray();
        assertThat(importacao.importar(planilha, "Rafael", "Chefe de TI").gravado()).isTrue();
        assertThat(repositorio.saldo("PAP-A4", "Depósito da TI")).get().extracting(Estoque.Saldo::quantidade).isEqualTo(1200);
        long movimentos = sql.sql("select count(*) from estoque_movimento").query(Long.class).single();
        assertThatThrownBy(() -> importacao.importar(planilha, "Rafael", "Chefe de TI")).isInstanceOf(RegraVioladaException.class);
        assertThat(sql.sql("select count(*) from estoque_movimento").query(Long.class).single()).isEqualTo(movimentos);
    }

    private ChamadoServico.Resultado fecharComPecas(String numero, List<EstoqueServico.PedidoPeca> pecas) {
        var pedido = new ChamadoServico.PedidoResultado("Fechado", "Troquei as peças e testei.", LocalDateTime.now().withSecond(0).withNano(0),
                "Diego", null, pecas);
        return chamados.comTrava(numero, () -> chamadoServico.registrar(chamados.porNumero(numero).orElseThrow(), pedido, "Diego", "Técnico"));
    }

    /** Peças no formulário Resultado: a baixa e o fechamento gravam juntos. */
    @Test
    void fecharComPecasGravaJuntoNoBanco() {
        fecharComPecas("177456", List.of(new EstoqueServico.PedidoPeca("TON-58A", null, 1)));
        assertThat(chamados.porNumero("177456")).get().extracting(c -> c.status()).isEqualTo(StatusChamado.FECHADO);
        assertThat(repositorio.saldo("TON-58A", "Depósito da TI")).get().extracting(Estoque.Saldo::quantidade).isEqualTo(2);
        assertThat(estoque.movimentos(null, null, null, "177456", null)).singleElement()
                .satisfies(m -> assertThat(m.tipo()).isEqualTo(Estoque.SAIDA_CHAMADO));
    }

    /**
     * Outro técnico tira o último cabo entre a conferência e a baixa: a baixa recusa com a trava e o banco desfaz tudo
     * (o chamado continua aberto). Aqui o saldo some de propósito, direto no banco, depois de conferido.
     */
    @Test
    void semSaldoNaHoraDaBaixaDesfazOChamado() {
        var baixa = estoque.conferirPecas(List.of(new EstoqueServico.PedidoPeca("CAB-C6", null, 1)), "Diego", "Técnico", new java.util.ArrayList<>());
        estoque.darSaida(new EstoqueServico.PedidoSaida("Saída", "CAB-C6", null, 1, "Rede do anexo", null), "Magno", "Técnico");
        assertThatThrownBy(() -> chamados.comTrava("177456", () -> {
            estoque.baixarPecas(baixa, chamados.porNumero("177456").orElseThrow());
            return null;
        })).isInstanceOf(RegraVioladaException.class).hasMessageContaining("tem 0 cx.");
        assertThat(estoque.movimentos(null, null, null, "177456", null)).isEmpty();
    }

    /**
     * Fechar com peça e dar saída para o mesmo chamado ao mesmo tempo, várias vezes: as duas pegam as travas na mesma ordem
     * (chamado e depois estoque), então nenhuma fica esperando a outra para sempre.
     */
    @Test
    void resultadoESaidaNoMesmoChamadoNaoSeTravam() throws Exception {
        for (int i = 0; i < 5; i++) {
            String numero = i % 2 == 0 ? "177455" : "177452";
            Callable<Object> fechar = () -> {
                var pedido = new ChamadoServico.PedidoResultado("Em andamento", "Rodada de teste.", LocalDateTime.now().withSecond(0).withNano(0),
                        "Diego", null, List.of(new EstoqueServico.PedidoPeca("MOU-USB", null, 1)));
                return chamados.comTrava(numero, () -> chamadoServico.registrar(chamados.porNumero(numero).orElseThrow(), pedido, "Diego", "Técnico"));
            };
            Callable<Object> sair = () -> estoque.darSaida(new EstoqueServico.PedidoSaida("Saída para chamado", "MOU-USB", null, 1, null, numero),
                    "Magno", "Técnico");
            try (var dois = Executors.newFixedThreadPool(2)) {
                for (Future<Object> f : dois.invokeAll(List.of(fechar, sair), 20, java.util.concurrent.TimeUnit.SECONDS)) {
                    assertThat(f.isCancelled()).as("ficou esperando").isFalse();
                    f.get();
                }
            }
        }
        assertThat(repositorio.saldo("MOU-USB", "Depósito da TI")).get().extracting(Estoque.Saldo::quantidade).isEqualTo(2);
    }

    @Test
    void cargaInicialTrazOsExemplosEOItemVoltaIgual() {
        assertThat(estoque.itens(null, null, null, false)).extracting(EstoqueServico.ItemVista::codigo).contains("TON-58A", "SSD-480");
        assertThat(repositorio.item("TON-58A")).get().extracting(Item::compativeis).isEqualTo(List.of("HP LaserJet Pro M428"));
        assertThat(estoque.ficha("SSD-480").saldos().get(0).custoMedio()).isEqualByComparingTo("219");
        assertThat(estoque.avisos("Técnico")).extracting(EstoqueServico.Aviso::codigo).containsExactly("CON-RJ45", "TON-58A");
    }

    @Test
    void saidaComChamadoEntradaEEstornoNoBanco() {
        var saida = estoque.darSaida(new EstoqueServico.PedidoSaida("Saída para chamado", "TON-58A", null, 1, null, "177456"), "Magno", "Técnico");
        assertThat(saida.nSemin()).isEqualTo("IM04");
        assertThat(chamados.porNumero("177456")).get().satisfies(c -> assertThat(c.andamento().get(c.andamento().size() - 1).texto()).startsWith("Peças: 1 un. Toner"));
        estoque.registrarEntrada(new EstoqueServico.PedidoEntrada("nota", LocalDate.now(), "HP", "99", null, null, null,
                List.of(new EstoqueServico.Linha("TON-58A", 2, new BigDecimal("410.10")))), "Rafael", "Chefe de TI");
        // (2 × 389,90 + 2 × 410,10) / 4 = 400
        assertThat(estoque.ficha("TON-58A").saldos().get(0)).satisfies(s -> {
            assertThat(s.quantidade()).isEqualTo(4);
            assertThat(s.custoMedio()).isEqualByComparingTo("400");
        });
        var estorno = estoque.estornar(saida.id(), new EstoqueServico.PedidoEstorno("Era outro toner"), "Rafael", "Chefe de TI");
        assertThat(estorno.estornoDe()).isEqualTo(saida.id());
        assertThat(estoque.ficha("TON-58A").movimentos()).filteredOn(m -> m.id() == saida.id()).singleElement()
                .satisfies(m -> assertThat(m.estornado()).isTrue());
    }

    @Test
    void movimentoNaoSeAlteraNemSeApaga() {
        assertThatThrownBy(() -> sql.sql("update estoque_movimento set quantidade = 99").update()).hasMessageContaining("não pode ser alterado");
        assertThatThrownBy(() -> sql.sql("delete from estoque_movimento").update()).hasMessageContaining("não pode ser alterado");
    }

    /** Dois técnicos tirando o último cabo ao mesmo tempo: com a trava, só um consegue e o saldo nunca fica negativo. */
    @Test
    void travaNaoDeixaDoisTirarOUltimo() throws Exception {
        Callable<Object> tirar = () -> estoque.darSaida(new EstoqueServico.PedidoSaida("Saída", "CAB-C6", null, 1, "Rede", null), "Magno", "Técnico");
        int certos = 0, recusados = 0;
        try (var dois = Executors.newFixedThreadPool(2)) {
            List<Future<Object>> r = dois.invokeAll(List.of(tirar, tirar));
            for (Future<Object> f : r) {
                try {
                    f.get();
                    certos++;
                } catch (java.util.concurrent.ExecutionException e) {
                    assertThat(e.getCause()).isInstanceOf(RegraVioladaException.class);
                    recusados++;
                }
            }
        }
        assertThat(certos).isEqualTo(1);
        assertThat(recusados).isEqualTo(1);
        assertThat(repositorio.saldo("CAB-C6", "Depósito da TI")).get().extracting(Estoque.Saldo::quantidade).isEqualTo(0);
    }
}

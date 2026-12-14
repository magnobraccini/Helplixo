package helplixo.web.estoque;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import helplixo.web.Cargos;
import helplixo.web.edicao.EdicaoController;
import helplixo.web.inventario.InventarioController;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Estoque: itens de exemplo, saída (com chamado), entrada, custo médio, estorno, permissões por cargo e modo edição. */
@SpringBootTest(properties = "helplixo.edicao.senha=senha-do-teste-unitario")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class EstoqueTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    String chave;

    @BeforeEach
    void entrarNaEdicao() throws Exception {
        String corpo = mvc.perform(post("/api/edicao/entrar").contentType(MediaType.APPLICATION_JSON).content("{\"senha\":\"senha-do-teste-unitario\"}"))
                .andReturn().getResponse().getContentAsString();
        chave = json.readTree(corpo).get("chave").asText();
    }

    private ResultActions enviar(MockHttpServletRequestBuilder r, Object corpo, String quem, String cargo, boolean comChave) throws Exception {
        r.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(corpo))
                .header(InventarioController.CABECALHO_USUARIO, quem).header(Cargos.CABECALHO, cargo);
        if (comChave) r.header(EdicaoController.CABECALHO, chave);
        return mvc.perform(r);
    }

    private ResultActions comoTecnico(MockHttpServletRequestBuilder r, Object corpo) throws Exception {
        return enviar(r, corpo, "Magno", "Técnico", false);
    }

    private ResultActions comoChefe(MockHttpServletRequestBuilder r, Object corpo) throws Exception {
        return enviar(r, corpo, "Rafael", "Chefe de TI", true);
    }

    private long id(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    // ---------- leitura ----------

    @Test
    void listaOsExemplosComSituacaoEAvisaOsAbaixoDoMinimo() throws Exception {
        mvc.perform(get("/api/estoque/itens").param("q", "toner"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].codigo", is("TON-58A")))
                .andExpect(jsonPath("$[0].quantidade", is(3)))
                .andExpect(jsonPath("$[0].situacao", is("abaixo")));
        // busca pelo modelo compatível, sem acento
        mvc.perform(get("/api/estoque/itens").param("q", "memoria")).andExpect(jsonPath("$[0].codigo", is("RAM-8D4")));
        mvc.perform(get("/api/estoque/itens").param("q", "laserjet")).andExpect(jsonPath("$[0].codigo", is("TON-58A")));
        mvc.perform(get("/api/estoque/itens").param("situacao", "atencao")).andExpect(jsonPath("$[*].codigo", hasItem("TEC-USB")));
        mvc.perform(get("/api/estoque/avisos").header(Cargos.CABECALHO, "Triagem"))
                .andExpect(jsonPath("$[*].codigo", contains("CON-RJ45", "TON-58A")));
    }

    @Test
    void fichaTemSaldoMovimentosEPrecos() throws Exception {
        mvc.perform(get("/api/estoque/itens/ssd-480"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.item.nome", is("SSD SATA 480 GB")))
                .andExpect(jsonPath("$.saldos[0].deposito", is("Depósito da TI")))
                .andExpect(jsonPath("$.saldos[0].quantidade", is(6)))
                .andExpect(jsonPath("$.saldos[0].custoMedio", is(219.0)))
                .andExpect(jsonPath("$.saldos[0].valorTotal", is(1314.0)))
                .andExpect(jsonPath("$.movimentos[0].tipo", is("Saldo inicial")))
                .andExpect(jsonPath("$.precos[0].valorUnitario", is(219.0)));
        mvc.perform(get("/api/estoque/itens/NAO-EXISTE")).andExpect(status().isNotFound());
    }

    // ---------- saída ----------

    @Test
    void saidaParaChamadoBaixaOSaldoEAnotaNoChamado() throws Exception {
        comoTecnico(post("/api/estoque/saidas"), Map.of("tipo", "Saída para chamado", "codigo", "ton-58a", "quantidade", 1, "chamado", "177456"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quantidade", is(-1)))
                .andExpect(jsonPath("$.nSemin", is("IM04")))
                .andExpect(jsonPath("$.valorUnitario", is(389.9)))
                .andExpect(jsonPath("$.quem", is("Magno")));
        mvc.perform(get("/api/estoque/itens/TON-58A")).andExpect(jsonPath("$.saldos[0].quantidade", is(2)));
        mvc.perform(get("/api/chamados/177456"))
                .andExpect(jsonPath("$.andamento[-1].texto", is("Peças: 1 un. Toner HP 58A (TON-58A).")))
                .andExpect(jsonPath("$.andamento[-1].tecnico", is("Magno")));
        mvc.perform(get("/api/estoque/movimentos").param("chamado", "177456")).andExpect(jsonPath("$", hasSize(1)));
    }

    // ---------- peças usadas no formulário Resultado do chamado ----------

    private Map<String, Object> resultado(String status, String anotacao, List<Map<String, Object>> pecas) {
        String agora = java.time.LocalDateTime.now().withSecond(0).withNano(0).minusMinutes(1).toString();
        return Map.of("status", status, "anotacao", anotacao, "quando", agora, "tecnico", "Diego", "pecas", pecas);
    }

    @Test
    void fecharComPecasBaixaOEstoqueEAnotaNoChamado() throws Exception {
        comoTecnico(post("/api/chamados/177456/resultado"), resultado("Fechado", "Troquei o toner e o cabo da impressora.",
                List.of(Map.of("codigo", "ton-58a", "quantidade", 1), Map.of("codigo", "CAB-C6", "deposito", "Depósito da TI", "quantidade", 1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chamado.status", is("Fechado")))
                .andExpect(jsonPath("$.chamado.andamento[-1].texto",
                        is("Peças: 1 un. Toner HP 58A (TON-58A), 1 cx. Cabo de rede Cat6 (caixa 305 m) (CAB-C6).")));
        mvc.perform(get("/api/estoque/itens/TON-58A")).andExpect(jsonPath("$.saldos[0].quantidade", is(2)));
        mvc.perform(get("/api/estoque/itens/CAB-C6")).andExpect(jsonPath("$.saldos[0].quantidade", is(0)));
        mvc.perform(get("/api/estoque/movimentos").param("chamado", "177456"))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].tipo", contains("Saída para chamado", "Saída para chamado")))
                .andExpect(jsonPath("$[*].quem", contains("Magno", "Magno")));
    }

    @Test
    void pecaSemSaldoNaoGravaNemOChamado() throws Exception {
        comoTecnico(post("/api/chamados/177456/resultado"), resultado("Fechado", "Troquei o toner e os conectores.",
                List.of(Map.of("codigo", "TON-58A", "quantidade", 1), Map.of("codigo", "CON-RJ45", "quantidade", 2))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", contains("Não há saldo suficiente de Conector RJ45 Cat6 em Depósito da TI: tem 0 pct.")));
        // a mesma peça em duas linhas soma
        comoTecnico(post("/api/chamados/177456/resultado"), resultado("Em andamento", "",
                List.of(Map.of("codigo", "TON-58A", "quantidade", 2), Map.of("codigo", "TON-58A", "quantidade", 2))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", containsString("tem 3 un.")));
        mvc.perform(get("/api/chamados/177456")).andExpect(jsonPath("$.status", is("Aberto")));
        mvc.perform(get("/api/estoque/itens/TON-58A")).andExpect(jsonPath("$.saldos[0].quantidade", is(3)));
        mvc.perform(get("/api/estoque/movimentos").param("chamado", "177456")).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void pecasConferemItemQuantidadeECargo() throws Exception {
        comoTecnico(post("/api/chamados/177456/resultado"), resultado("Em andamento", "Aguardando peça.",
                List.of(Map.of("codigo", "XYZ-1", "quantidade", 1), Map.of("codigo", "MOU-USB", "quantidade", 0))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", contains("Peça XYZ-1: não encontrei o item XYZ-1.",
                        "Peça MOU-USB: a quantidade é um número inteiro de 1 a 1000000.")));
        enviar(post("/api/chamados/177456/resultado"), resultado("Em andamento", "Aguardando peça.",
                List.of(Map.of("codigo", "MOU-USB", "quantidade", 1))), "Bia", "Triagem", false)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", contains("O perfil Triagem não dá baixa em peças: só Técnico e Chefe de TI.")));
        // sem peças, a Triagem segue registrando o andamento como antes
        enviar(post("/api/chamados/177456/resultado"), resultado("Em andamento", "Aguardando peça.", List.of()), "Bia", "Triagem", false)
                .andExpect(status().isOk());
    }

    @Test
    void naoDeixaOSaldoFicarNegativo() throws Exception {
        comoTecnico(post("/api/estoque/saidas"), Map.of("tipo", "Saída", "codigo", "TON-58A", "quantidade", 4, "motivo", "Reserva da SEFAZ"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("Não há saldo suficiente de Toner HP 58A em Depósito da TI: tem 3 un.")));
    }

    @Test
    void saidaConfereTipoMotivoEChamado() throws Exception {
        comoTecnico(post("/api/estoque/saidas"), Map.of("tipo", "Perda ou avaria", "codigo", "MOU-USB", "quantidade", 1))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", hasItem("Escreva o motivo da perda ou avaria.")));
        comoTecnico(post("/api/estoque/saidas"), Map.of("tipo", "Saída para chamado", "codigo", "MOU-USB", "quantidade", 1, "chamado", "1"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", hasItem("Não encontrei o chamado 1.")));
        comoTecnico(post("/api/estoque/saidas"), Map.of("tipo", "Empréstimo", "codigo", "MOU-USB", "quantidade", 0))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", hasSize(2)));
    }

    @Test
    void triagemSoConsulta() throws Exception {
        enviar(post("/api/estoque/saidas"), Map.of("tipo", "Saída", "codigo", "MOU-USB", "quantidade", 1, "motivo", "x"), "Lúcia", "Triagem", false)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", containsString("não movimenta o estoque")));
        enviar(post("/api/estoque/saidas"), Map.of("tipo", "Saída", "codigo", "MOU-USB", "quantidade", 1, "motivo", "x"), "", "", false)
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void transferenciaPrecisaDeOutroDepositoDoSetor() throws Exception {
        comoTecnico(post("/api/estoque/transferencias"), Map.of("codigo", "MOU-USB", "de", "Depósito da TI", "para", "Depósito da TI", "quantidade", 1))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("O destino precisa ser outro depósito.")));
        comoTecnico(post("/api/estoque/transferencias"), Map.of("codigo", "MOU-USB", "de", "Depósito da TI", "para", "Almoxarifado", "quantidade", 1))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("Não encontrei o depósito Almoxarifado.")));
    }

    // ---------- cadastro e entrada (modo edição, Chefe) ----------

    @Test
    void cadastroEntradaECustoMedio() throws Exception {
        Map<String, Object> item = Map.of("codigo", " hd-ext1 ", "nome", "HD externo 1 TB", "categoria", "Peças", "unidade", "un.",
                "compativeis", List.of(" ", "Dell OptiPlex 7090", "dell optiplex 7090"));
        comoChefe(post("/api/estoque/itens"), item)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.codigo", is("HD-EXT1")))
                .andExpect(jsonPath("$.compativeis", contains("Dell OptiPlex 7090")))
                .andExpect(jsonPath("$.criadoPor", is("Rafael")));
        comoChefe(post("/api/estoque/itens"), item).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", hasItem("Já existe um item com o código HD-EXT1.")));

        String hoje = LocalDate.now().toString();
        comoChefe(post("/api/estoque/entradas"), Map.of("origem", "nota", "dia", hoje, "fornecedor", "Dell", "notaFiscal", "123",
                "itens", List.of(Map.of("codigo", "HD-EXT1", "quantidade", 2, "valorUnitario", 300), Map.of("codigo", "SSD-480", "quantidade", 2, "valorUnitario", 239))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.movimentos", hasSize(2)));
        // SSD: (6 × 219 + 2 × 239) / 8 = 224
        mvc.perform(get("/api/estoque/itens/SSD-480"))
                .andExpect(jsonPath("$.saldos[0].quantidade", is(8)))
                .andExpect(jsonPath("$.saldos[0].custoMedio", is(224.0)))
                .andExpect(jsonPath("$.precos[0].fornecedor", is("Dell")))
                .andExpect(jsonPath("$.precos[0].valorUnitario", is(239.0)))
                .andExpect(jsonPath("$.precos[1].valorUnitario", is(219.0)));
    }

    @Test
    void entradaPorContratoNaoTemValorENaoMudaOCusto() throws Exception {
        String hoje = LocalDate.now().toString();
        comoChefe(post("/api/estoque/entradas"), Map.of("origem", "contrato", "dia", hoje, "fornecedor", "Simpress", "contrato", "045/2025",
                "itens", List.of(Map.of("codigo", "TON-58A", "quantidade", 2, "valorUnitario", 10))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", hasItem("Linha 1: entrada por contrato não tem valor unitário.")));
        comoChefe(post("/api/estoque/entradas"), Map.of("origem", "contrato", "dia", hoje, "fornecedor", "Simpress", "contrato", "045/2025",
                "itens", List.of(Map.of("codigo", "TON-58A", "quantidade", 2))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.movimentos[0].tipo", is("Entrada por contrato")));
        mvc.perform(get("/api/estoque/itens/TON-58A"))
                .andExpect(jsonPath("$.saldos[0].quantidade", is(5)))
                .andExpect(jsonPath("$.saldos[0].custoMedio", is(389.9)));
    }

    @Test
    void entradaConfereOsCampos() throws Exception {
        comoChefe(post("/api/estoque/entradas"), Map.of("origem", "nota", "dia", LocalDate.now().plusDays(1).toString(), "itens",
                List.of(Map.of("codigo", "X", "quantidade", 1, "valorUnitario", 1), Map.of("codigo", "MOU-USB", "quantidade", 1))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", hasItem("O dia da entrada não pode estar no futuro.")))
                .andExpect(jsonPath("$.erros", hasItem("Informe o fornecedor.")))
                .andExpect(jsonPath("$.erros", hasItem("Informe o número da nota fiscal.")))
                .andExpect(jsonPath("$.erros", hasItem("Linha 1: não encontrei o item X.")))
                .andExpect(jsonPath("$.erros", hasItem("Linha 2: informe o valor unitário (maior que zero).")));
    }

    @Test
    void cadastroEEntradaPedemModoEdicaoEChefe() throws Exception {
        Map<String, Object> item = Map.of("codigo", "PEN-32", "nome", "Pen drive 32 GB", "categoria", "Periféricos", "unidade", "un.");
        enviar(post("/api/estoque/itens"), item, "Rafael", "Chefe de TI", false).andExpect(status().isForbidden());
        enviar(post("/api/estoque/itens"), item, "Magno", "Técnico", true)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("O perfil Técnico não cadastra itens: só o Chefe de TI.")));
    }

    @Test
    void naoDesativaItemComSaldoEMudaOMinimo() throws Exception {
        comoChefe(put("/api/estoque/itens/MOU-USB"), Map.of("nome", "Mouse óptico USB", "categoria", "Periféricos", "unidade", "un.", "ativo", false))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("O item ainda tem 12 un. em estoque: dê saída antes de desativar.")));
        comoChefe(put("/api/estoque/itens/CON-RJ45"), Map.of("nome", "Conector RJ45 Cat6", "categoria", "Cabos e rede", "unidade", "pct.", "ativo", false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ativo", is(false)));
        mvc.perform(get("/api/estoque/avisos")).andExpect(jsonPath("$[*].codigo", not(hasItem("CON-RJ45"))));
        comoChefe(put("/api/estoque/itens/MOU-USB/minimo"), Map.of("minimo", 20))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.situacao", is("abaixo")));
    }

    // ---------- estorno ----------

    @Test
    void tecnicoEstornaOProprioMovimentoUmaVez() throws Exception {
        long saida = id(comoTecnico(post("/api/estoque/saidas"), Map.of("tipo", "Saída", "codigo", "MOU-USB", "quantidade", 2, "motivo", "Troca na SEAD")));
        enviar(post("/api/estoque/movimentos/" + saida + "/estorno"), Map.of("motivo", "Digitei errado"), "Magno", "Técnico", false)
                .andExpect(status().isForbidden());
        enviar(post("/api/estoque/movimentos/" + saida + "/estorno"), Map.of("motivo", "Digitei errado"), "Diego", "Técnico", true)
                .andExpect(status().isUnprocessableEntity());
        enviar(post("/api/estoque/movimentos/" + saida + "/estorno"), Map.of("motivo", "Digitei errado"), "Magno", "Técnico", true)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tipo", is("Estorno")))
                .andExpect(jsonPath("$.quantidade", is(2)))
                .andExpect(jsonPath("$.estornoDe", is((int) saida)));
        enviar(post("/api/estoque/movimentos/" + saida + "/estorno"), Map.of("motivo", "De novo"), "Magno", "Técnico", true)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("Este movimento já foi estornado.")));
        mvc.perform(get("/api/estoque/itens/MOU-USB"))
                .andExpect(jsonPath("$.saldos[0].quantidade", is(12)))
                .andExpect(jsonPath("$.movimentos[1].estornado", is(true)));
    }

    @Test
    void estornoDeEntradaJaConsumidaSeriaNegativo() throws Exception {
        mvc.perform(get("/api/estoque/itens/CAB-C6")).andExpect(jsonPath("$.movimentos[0].tipo", is("Saldo inicial")));
        long inicial = json.readTree(mvc.perform(get("/api/estoque/itens/CAB-C6")).andReturn().getResponse().getContentAsString())
                .get("movimentos").get(0).get("id").asLong();
        comoTecnico(post("/api/estoque/saidas"), Map.of("tipo", "Saída", "codigo", "CAB-C6", "quantidade", 1, "motivo", "Rede do 2º andar"))
                .andExpect(status().isCreated());
        comoChefe(post("/api/estoque/movimentos/" + inicial + "/estorno"), Map.of("motivo", "Teste"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", containsString("ficaria negativo")));
    }

    @Test
    void saldoInicialSoUmaVezPorItem() throws Exception {
        comoChefe(post("/api/estoque/saldo-inicial"), Map.of("itens", List.of(Map.of("codigo", "MOU-USB", "quantidade", 5))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("Estes itens já têm movimentos em Depósito da TI: MOU-USB.")));
        comoChefe(post("/api/estoque/itens"), Map.of("codigo", "FON-500", "nome", "Fonte ATX 500 W", "categoria", "Peças", "unidade", "un."))
                .andExpect(status().isCreated());
        comoChefe(post("/api/estoque/saldo-inicial"), Map.of("itens", List.of(Map.of("codigo", "FON-500", "quantidade", 3, "valorUnitario", 180))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$[0].tipo", is("Saldo inicial")))
                .andExpect(jsonPath("$[0].motivo", is("Cópia do sistema atual")));
        mvc.perform(get("/api/estoque/itens/FON-500")).andExpect(jsonPath("$.saldos[0].custoMedio", is(180.0)));
    }
}

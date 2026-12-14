package helplixo.web.estoque;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import helplixo.web.Cargos;
import helplixo.web.edicao.EdicaoController;
import helplixo.web.inventario.InventarioController;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** A cópia do sistema atual: confere sem gravar, grava tudo junto, e recusa planilha errada sem gravar nada. Só dados de exemplo. */
@SpringBootTest(properties = "helplixo.edicao.senha=senha-do-teste-unitario")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ImportacaoEstoqueTest {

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

    private static byte[] exemplo() throws Exception {
        return new ClassPathResource("estoque/planilha-exemplo.csv").getContentAsByteArray();
    }

    private ResultActions enviar(byte[] arquivo, boolean gravar, String quem, String cargo) throws Exception {
        return mvc.perform(post("/api/estoque/importacao").param("gravar", String.valueOf(gravar)).contentType("text/csv").content(arquivo)
                .header(InventarioController.CABECALHO_USUARIO, quem).header(Cargos.CABECALHO, cargo).header(EdicaoController.CABECALHO, chave));
    }

    private ResultActions comoChefe(byte[] arquivo, boolean gravar) throws Exception {
        return enviar(arquivo, gravar, "Rafael", "Chefe de TI");
    }

    @Test
    void conferirMostraORelatorioENaoGrava() throws Exception {
        comoChefe(exemplo(), false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gravado", is(false)))
                .andExpect(jsonPath("$.linhas", is(4)))
                .andExpect(jsonPath("$.itensNovos", is(4)))
                .andExpect(jsonPath("$.erros", hasSize(0)))
                .andExpect(jsonPath("$.avisos", contains("Linha 4: PAP-A4 entra sem custo (custo médio zero até a primeira compra).")))
                // 4 × 289,90 + 10 × 35,50 = 1.514,60
                .andExpect(jsonPath("$.depositos[0].deposito", is("Depósito da TI")))
                .andExpect(jsonPath("$.depositos[0].unidades", is(1214)))
                .andExpect(jsonPath("$.depositos[0].valor", is(1514.6)))
                .andExpect(jsonPath("$.conferidas[2].nome", is("Papel A4; caixa com 10 resmas")));
        mvc.perform(get("/api/estoque/itens").param("q", "HDD")).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void gravarCadastraMinimoESaldoInicialEUmaVezSo() throws Exception {
        comoChefe(exemplo(), true).andExpect(status().isOk()).andExpect(jsonPath("$.gravado", is(true)));
        mvc.perform(get("/api/estoque/itens/HDD-1TB"))
                .andExpect(jsonPath("$.item.nome", is("HD SATA 1 TB")))
                .andExpect(jsonPath("$.saldos[0].quantidade", is(4)))
                .andExpect(jsonPath("$.saldos[0].minimo", is(2)))
                .andExpect(jsonPath("$.saldos[0].custoMedio", is(289.9)))
                .andExpect(jsonPath("$.movimentos[0].tipo", is("Saldo inicial")))
                .andExpect(jsonPath("$.movimentos[0].motivo", is("Cópia do sistema atual")));
        // quantidade zero: o item e o mínimo entram, sem movimento
        mvc.perform(get("/api/estoque/itens/FIL-CAT6"))
                .andExpect(jsonPath("$.saldos[0].quantidade", is(0)))
                .andExpect(jsonPath("$.saldos[0].minimo", is(3)))
                .andExpect(jsonPath("$.movimentos", hasSize(0)));
        mvc.perform(get("/api/estoque/itens/PAP-A4")).andExpect(jsonPath("$.saldos[0].quantidade", is(1200)));
        // de novo: os itens já têm saldo inicial, nada entra duas vezes
        comoChefe(exemplo(), true)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", hasItem("Linha 2: o item HDD-1TB já tem movimentos em Depósito da TI (o saldo inicial entra uma vez só).")));
    }

    @Test
    void linhaErradaNaoGravaNada() throws Exception {
        String csv = """
                codigo,nome,categoria,unidade,deposito,quantidade,minimo,custo
                NOV-1,Item novo,Peças,un.,Depósito da TI,2,0,10.50
                TON-58A,Outro nome,Impressão,un.,Depósito da TI,1,0,
                X,Sem categoria,Bebidas,litro,Depósito do RH,-1,0,abc
                """;
        comoChefe(csv.getBytes(StandardCharsets.UTF_8), true)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", contains(
                        "Linha 3: o código TON-58A já é do item Toner HP 58A (aqui está \"Outro nome\").",
                        "Linha 3: o item TON-58A já tem movimentos em Depósito da TI (o saldo inicial entra uma vez só).",
                        "Linha 4: o código \"X\" não serve (2 a 20 letras, números ou traços).",
                        "Linha 4: categoria \"Bebidas\" não existe (use: Impressão, Periféricos, Peças, Cabos e rede, Limpeza, Outros).",
                        "Linha 4: unidade \"litro\" não existe (use: un., cx., pct., m, rolo).",
                        "Linha 4: não encontrei o depósito \"Depósito do RH\" (cadastre antes de copiar).",
                        "Linha 4: a quantidade é um número inteiro de 0 a 1000000.",
                        "Linha 4: o custo \"abc\" não é um valor de 0 a 9.999.999,99.")));
        mvc.perform(get("/api/estoque/itens").param("q", "NOV-1")).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void cabecalhoErradoEArquivoVazio() throws Exception {
        comoChefe("codigo;nome;quantidade\nA1;B;1".getBytes(StandardCharsets.UTF_8), false)
                .andExpect(jsonPath("$.erros[0]", is("Faltam colunas no cabeçalho: categoria, unidade, deposito, minimo, custo. "
                        + "O cabeçalho é: codigo;nome;categoria;unidade;deposito;quantidade;minimo;custo.")));
        comoChefe(new byte[0], false).andExpect(jsonPath("$.erros[0]", is("A planilha está vazia.")));
    }

    @Test
    void planilhaDoExcelNoWindowsTambemServe() throws Exception {
        String csv = "codigo;nome;categoria;unidade;deposito;quantidade;minimo;custo\nMOU-SF;Mouse sem fio;Periféricos;un.;Depósito da TI;3;1;59,90\n";
        comoChefe(csv.getBytes(Charset.forName("windows-1252")), false)
                .andExpect(jsonPath("$.erros", hasSize(0)))
                .andExpect(jsonPath("$.conferidas[0].categoria", is("Periféricos")));
    }

    @Test
    void soOChefeEmModoEdicao() throws Exception {
        enviar(exemplo(), false, "Magno", "Técnico")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("O perfil Técnico não copia o estoque do sistema atual: só o Chefe de TI.")));
        int semChave = mvc.perform(post("/api/estoque/importacao").contentType("text/csv").content(exemplo())
                .header(InventarioController.CABECALHO_USUARIO, "Rafael").header(Cargos.CABECALHO, "Chefe de TI")).andReturn().getResponse().getStatus();
        assertThat(semChave).isNotEqualTo(200);
    }

    @Test
    void divideALinhaRespeitandoAspas() {
        assertThat(ImportacaoEstoque.dividir("A;\"B; c\";\"diz \"\"oi\"\"\";", ';')).containsExactly("A", "B; c", "diz \"oi\"", "");
        assertThat(ImportacaoEstoque.decimal("1.234,50")).isEqualByComparingTo("1234.50");
        assertThat(ImportacaoEstoque.decimal("R$ 389,90")).isEqualByComparingTo("389.90");
        assertThat(ImportacaoEstoque.decimal("12,3,4")).isNull();
    }
}

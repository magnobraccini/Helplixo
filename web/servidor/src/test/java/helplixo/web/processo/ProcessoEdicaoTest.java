package helplixo.web.processo;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import helplixo.web.edicao.EdicaoController;
import helplixo.web.inventario.InventarioController;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Criar pastas, criar e editar processos, anexos e imagens. Tudo exige o modo edição e fica na memória. */
@SpringBootTest(properties = "helplixo.edicao.senha=senha-do-teste-unitario")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ProcessoEdicaoTest {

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

    private ResultActions enviar(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder r, Object corpo, boolean comChave) throws Exception {
        r.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(corpo));
        if (comChave) r.header(EdicaoController.CABECALHO, chave);
        return mvc.perform(r);
    }

    private Map<String, Object> processo(String titulo) {
        return Map.of("titulo", titulo, "descricao", "Para quando o mouse não responde.", "tags", List.of("mouse", " ", "mouse"),
                "conteudo", List.of(Map.of("tipo", "HEADING", "texto", "Antes de começar"), Map.of("tipo", "PARAGRAPH", "texto", "Troque as pilhas."),
                        Map.of("tipo", "LINK", "texto", "Manual", "url", "https://exemplo.gov.br/manual")));
    }

    private String criarProcesso(String titulo) throws Exception {
        String corpo = enviar(post("/api/processos"), processo(titulo), true).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(corpo).at("/processo/id").asText();
    }

    @Test
    void criaPastaEProcessoQueEntramNaArvoreENaBusca() throws Exception {
        String corpo = enviar(post("/api/processos/pastas"), Map.of("nome", "Periféricos"), true)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.nome", is("Periféricos"))).andReturn().getResponse().getContentAsString();
        String pasta = json.readTree(corpo).get("id").asText();

        var pedido = new java.util.HashMap<>(processo("Mouse sem fio parou"));
        pedido.put("pasta", pasta);
        enviar(post("/api/processos"), pedido, true)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.caminho", contains("Periféricos")))
                .andExpect(jsonPath("$.processo.tags", contains("mouse")))
                .andExpect(jsonPath("$.processo.conteudo", hasSize(3)))
                .andExpect(jsonPath("$.processo.conteudo[0].id", notNullValue()));
        mvc.perform(get("/api/processos/arvore")).andExpect(jsonPath("$.pastas[*].nome", hasItem("Periféricos")));
        mvc.perform(get("/api/processos").param("q", "pilhas")).andExpect(jsonPath("$[0].titulo", is("Mouse sem fio parou")));
    }

    @Test
    void editarTrocaOConteudoEGuardaACriacao() throws Exception {
        String id = criarProcesso("Mouse sem fio parou");
        var pedido = Map.of("titulo", "Mouse sem fio não responde", "conteudo", List.of(Map.of("tipo", "WARNING", "texto", "Desligue o PC antes.")));
        enviar(put("/api/processos/" + id), pedido, true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processo.titulo", is("Mouse sem fio não responde")))
                .andExpect(jsonPath("$.processo.conteudo[*].tipo", contains("WARNING")))
                .andExpect(jsonPath("$.processo.criadoEm", notNullValue()));
    }

    @Test
    void regrasDoProcesso() throws Exception {
        var ruim = Map.of("titulo", " ", "pasta", "99999999-0000-0000-0000-000000000000",
                "conteudo", List.of(Map.of("tipo", "PARAGRAPH", "texto", " "), Map.of("tipo", "IMAGE", "texto", "legenda")));
        enviar(post("/api/processos"), ruim, true)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", hasItems("Dê um título ao processo.", "A pasta escolhida não existe.",
                        "Bloco 1: escreva o texto (ou apague o bloco).", "Bloco 2: escolha a imagem.")));
        criarProcesso("Mouse sem fio parou");
        enviar(post("/api/processos"), processo("mouse sem fio parou"), true)
                .andExpect(jsonPath("$.erros[0]", is("Já existe um processo \"mouse sem fio parou\" nesta pasta.")));
    }

    @Test
    void semModoEdicaoDa403() throws Exception {
        enviar(post("/api/processos"), processo("X"), false).andExpect(status().isForbidden());
        enviar(post("/api/processos/pastas"), Map.of("nome", "X"), false).andExpect(status().isForbidden());
    }

    @Test
    void anexosRespeitamOsLimitesEPodemSerBaixados() throws Exception {
        String id = criarProcesso("Mouse sem fio parou");
        var pdf = new MockMultipartFile("arquivo", "manual do mouse.pdf", "application/pdf", "%PDF-1.4 conteudo".getBytes());
        String corpo = mvc.perform(multipart("/api/processos/" + id + "/anexos").file(pdf).header(EdicaoController.CABECALHO, chave)
                        .header(InventarioController.CABECALHO_USUARIO, "Magno"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.categoria", is("documento")))
                .andExpect(jsonPath("$.quem", is("Magno")))
                .andExpect(jsonPath("$.hash", notNullValue()))
                .andReturn().getResponse().getContentAsString();
        String anexo = json.readTree(corpo).get("id").asText();
        mvc.perform(get("/api/processos/" + id + "/anexos/" + anexo))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("attachment")))
                .andExpect(content().bytes("%PDF-1.4 conteudo".getBytes()));
        mvc.perform(get("/api/processos/" + id + "/anexos")).andExpect(jsonPath("$[0].nome", is("manual do mouse.pdf")));

        var exe = new MockMultipartFile("arquivo", "driver.exe", "application/octet-stream", new byte[] {1, 2});
        mvc.perform(multipart("/api/processos/" + id + "/anexos").file(exe).header(EdicaoController.CABECALHO, chave))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("Programas (.exe) só podem ser anexados dentro de um .zip.")));
        var grande = new MockMultipartFile("arquivo", "foto.png", "image/png", new byte[(int) (10 * ProcessoEdicaoServico.MB + 1)]);
        mvc.perform(multipart("/api/processos/" + id + "/anexos").file(grande).header(EdicaoController.CABECALHO, chave))
                .andExpect(jsonPath("$.erros[0]", is("foto.png passa do limite de 10 MB para imagens.")));
    }

    @Test
    void anexoDisfarcadoEhRecusado() throws Exception {
        String id = criarProcesso("Impressora sem papel");
        String url = "/api/processos/" + id + "/anexos";
        // um programa renomeado para .pdf
        var exe = new MockMultipartFile("arquivo", "manual.pdf", "application/pdf", new byte[] {'M', 'Z', 0, 0, 1});
        mvc.perform(multipart(url).file(exe).header(EdicaoController.CABECALHO, chave))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("manual.pdf é um programa com outra extensão. Programas só podem ser anexados dentro de um .zip.")));
        // uma página HTML com nome de imagem
        var falsa = new MockMultipartFile("arquivo", "tela.png", "image/png", "<html><script>alert(1)</script>".getBytes());
        mvc.perform(multipart(url).file(falsa).header(EdicaoController.CABECALHO, chave))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("tela.png não é uma imagem .png de verdade (o conteúdo não confere com a extensão).")));
        // nome enorme
        var nomeLongo = new MockMultipartFile("arquivo", "a".repeat(200) + ".txt", "text/plain", "ok".getBytes());
        mvc.perform(multipart(url).file(nomeLongo).header(EdicaoController.CABECALHO, chave))
                .andExpect(status().isUnprocessableEntity());
        // uma imagem de verdade passa, e o download avisa o navegador para não "adivinhar" o tipo
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0};
        String corpo = mvc.perform(multipart(url).file(new MockMultipartFile("arquivo", "tela.png", "image/png", png))
                        .header(EdicaoController.CABECALHO, chave))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String anexo = json.readTree(corpo).get("id").asText();
        mvc.perform(get(url + "/" + anexo))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Type", "image/png"));
    }

    @Test
    void imagemDaPastaDeDadosNaoDeixaSairDaPasta() throws Exception {
        mvc.perform(get("/api/processos/imagem").param("caminho", "../application.properties")).andExpect(status().isNotFound());
        mvc.perform(get("/api/processos/imagem").param("caminho", "anexos/../../chamados.json")).andExpect(status().isNotFound());
        mvc.perform(get("/api/processos/imagem").param("caminho", "anexos/nao-existe.png")).andExpect(status().isNotFound());
    }
}

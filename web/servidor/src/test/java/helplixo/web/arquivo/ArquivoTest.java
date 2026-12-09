package helplixo.web.arquivo;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import helplixo.web.Cargos;
import helplixo.web.edicao.EdicaoController;
import helplixo.web.inventario.InventarioController;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Anexos dos chamados e das máquinas (fase 1, item 1). Na memória; quem faz vem de X-Usuario e X-Cargo. */
@SpringBootTest(properties = "helplixo.edicao.senha=senha-do-teste-unitario")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ArquivoTest {

    static final String ABERTO = "177457", FECHADO = "177449", MAQUINA = "CC1261";

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    private static MockMultipartFile pdf(String nome, String texto) {
        return new MockMultipartFile("arquivo", nome, "application/pdf", ("%PDF-1.7 " + texto).getBytes(StandardCharsets.UTF_8));
    }

    private static MockHttpServletRequestBuilder como(MockHttpServletRequestBuilder r, String usuario, String cargo) {
        return r.header(InventarioController.CABECALHO_USUARIO, usuario).header(Cargos.CABECALHO, cargo);
    }

    private ResultActions anexar(String numero, MockMultipartFile arquivo, String usuario, String cargo) throws Exception {
        return mvc.perform(como(multipart("/api/chamados/" + numero + "/arquivos").file(arquivo), usuario, cargo));
    }

    private String id(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString()).get("id").asText();
    }

    private String chaveDeEdicao() throws Exception {
        String corpo = mvc.perform(post("/api/edicao/entrar").contentType(MediaType.APPLICATION_JSON).content("{\"senha\":\"senha-do-teste-unitario\"}"))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(corpo).get("chave").asText();
    }

    @Test
    void triagemAnexaNoChamadoAbertoEOArquivoVoltaInteiro() throws Exception {
        String id = id(anexar(ABERTO, pdf("erro na tela.pdf", "a"), "Lúcia", "Triagem")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.dono", is("chamado")))
                .andExpect(jsonPath("$.donoId", is(ABERTO)))
                .andExpect(jsonPath("$.categoria", is("documento")))
                .andExpect(jsonPath("$.quem", is("Lúcia"))));

        mvc.perform(get("/api/chamados/" + ABERTO + "/arquivos")).andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].nome", is("erro na tela.pdf")));
        mvc.perform(get("/api/chamados/" + ABERTO + "/arquivos/" + id))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", startsWith("attachment")))
                .andExpect(content().string("%PDF-1.7 a"));
        // outro chamado não enxerga o arquivo
        mvc.perform(get("/api/chamados/177456/arquivos/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void chamadoInexistenteDa404() throws Exception {
        anexar("999999", pdf("a.pdf", "a"), "Lúcia", "Triagem").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erros[0]", is("Chamado não encontrado.")));
    }

    @Test
    void mesmasRegrasDosProcessos() throws Exception {
        var exe = new MockMultipartFile("arquivo", "driver.exe", "application/octet-stream", new byte[] {'M', 'Z', 1});
        anexar(ABERTO, exe, "Diego", "Técnico").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("Programas (.exe) só podem ser anexados dentro de um .zip.")));
        var html = new MockMultipartFile("arquivo", "tela.png", "image/png", "<html>".getBytes(StandardCharsets.UTF_8));
        anexar(ABERTO, html, "Diego", "Técnico").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("tela.png não é uma imagem .png de verdade (o conteúdo não confere com a extensão).")));
    }

    @Test
    void oMesmoArquivoNaoEntraDuasVezes() throws Exception {
        anexar(ABERTO, pdf("nota.pdf", "igual"), "Diego", "Técnico").andExpect(status().isCreated());
        anexar(ABERTO, pdf("nota (1).pdf", "igual"), "Diego", "Técnico").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("Este arquivo já está anexado, com o nome nota.pdf.")));
        // em outro chamado, pode
        anexar("177456", pdf("nota.pdf", "igual"), "Diego", "Técnico").andExpect(status().isCreated());
    }

    @Test
    void semQuemFazNaoAnexa() throws Exception {
        mvc.perform(multipart("/api/chamados/" + ABERTO + "/arquivos").file(pdf("a.pdf", "a"))).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("Informe quem está fazendo (nome e cargo).")));
    }

    @Test
    void chamadoFechadoSoOChefeAnexa() throws Exception {
        anexar(FECHADO, pdf("a.pdf", "a"), "Diego", "Técnico").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("O chamado está fechado: só o Chefe de TI pode anexar arquivos nele.")));
        anexar(FECHADO, pdf("a.pdf", "a"), "Magno", "Chefe de TI").andExpect(status().isCreated());
    }

    @Test
    void apagarSoQuemEnviouOuOChefe() throws Exception {
        String id = id(anexar(ABERTO, pdf("a.pdf", "a"), "Diego", "Técnico"));
        String url = "/api/chamados/" + ABERTO + "/arquivos/" + id;
        mvc.perform(como(delete(url), "Rafael", "Técnico")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("Só quem enviou (Diego) ou o Chefe de TI pode apagar este arquivo.")));
        mvc.perform(como(delete(url), "diego", "Técnico")).andExpect(status().isNoContent());
        mvc.perform(get("/api/chamados/" + ABERTO + "/arquivos")).andExpect(jsonPath("$", hasSize(0)));

        String outro = id(anexar(ABERTO, pdf("b.pdf", "b"), "Diego", "Técnico"));
        mvc.perform(como(delete("/api/chamados/" + ABERTO + "/arquivos/" + outro), "Magno", "Chefe de TI")).andExpect(status().isNoContent());
    }

    @Test
    void maquinaExigeOModoEdicao() throws Exception {
        String url = "/api/inventario/" + MAQUINA + "/arquivos";
        mvc.perform(multipart(url).file(pdf("nota fiscal.pdf", "nf")).header(InventarioController.CABECALHO_USUARIO, "Magno"))
                .andExpect(status().isForbidden());
        String chave = chaveDeEdicao();
        String id = id(mvc.perform(multipart(url).file(pdf("nota fiscal.pdf", "nf")).header(EdicaoController.CABECALHO, chave)
                        .header(InventarioController.CABECALHO_USUARIO, "Magno"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.dono", is("maquina"))));
        mvc.perform(get(url)).andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(get("/api/inventario/ZZ999/arquivos")).andExpect(status().isNotFound());

        mvc.perform(delete(url + "/" + id).header(InventarioController.CABECALHO_USUARIO, "Magno")).andExpect(status().isForbidden());
        mvc.perform(delete(url + "/" + id).header(EdicaoController.CABECALHO, chave).header(InventarioController.CABECALHO_USUARIO, "Magno"))
                .andExpect(status().isNoContent());
    }

    @Test
    void imagemAbreNoNavegador() throws Exception {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
        String id = id(anexar(ABERTO, new MockMultipartFile("arquivo", "tela.png", "image/png", png), "Lúcia", "Triagem"));
        mvc.perform(get("/api/chamados/" + ABERTO + "/arquivos/" + id))
                .andExpect(header().string("Content-Disposition", startsWith("inline")))
                .andExpect(header().string("Content-Type", "image/png"));
    }
}

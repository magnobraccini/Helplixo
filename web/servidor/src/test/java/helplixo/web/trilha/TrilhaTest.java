package helplixo.web.trilha;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import helplixo.web.Cargos;
import helplixo.web.edicao.EdicaoController;
import helplixo.web.inventario.InventarioController;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Trilha de auditoria (fase 1, item 2), com o login desligado: quem faz vem de X-Usuario e X-Cargo. */
@SpringBootTest(properties = "helplixo.edicao.senha=${helplixo.login.senha-inicial}")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class TrilhaTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    Trilha trilha;

    @Value("${helplixo.login.senha-inicial}")
    String senhaDeEdicao;

    private static MockHttpServletRequestBuilder como(MockHttpServletRequestBuilder r, String usuario, String cargo) {
        return r.header(InventarioController.CABECALHO_USUARIO, usuario).header(Cargos.CABECALHO, cargo);
    }

    private String chaveDeEdicao() throws Exception {
        String corpo = mvc.perform(como(post("/api/edicao/entrar"), "Magno", "Técnico").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("senha", senhaDeEdicao)))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(corpo).get("chave").asText();
    }

    private Evento ultimo() {
        return trilha.buscar(null, null, null).get(0);
    }

    @Test
    void anexarEApagarNoChamadoFicamNaTrilha() throws Exception {
        var pdf = new MockMultipartFile("arquivo", "erro na tela.pdf", "application/pdf", "%PDF-1.7 a".getBytes(StandardCharsets.UTF_8));
        String corpo = mvc.perform(como(multipart("/api/chamados/177457/arquivos").file(pdf), "Lúcia", "Triagem"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Evento anexou = ultimo();
        assertThat(anexou.tipo()).isEqualTo(Evento.ANEXO);
        assertThat(anexou.acao()).isEqualTo("anexou");
        assertThat(anexou.objeto()).isEqualTo("chamado 177457");
        assertThat(anexou.quem()).isEqualTo("Lúcia");
        assertThat(anexou.cargo()).isEqualTo("Triagem");
        assertThat(anexou.detalhe()).startsWith("erro na tela.pdf (");

        String id = json.readTree(corpo).get("id").asText();
        mvc.perform(como(delete("/api/chamados/177457/arquivos/" + id), "Rafael", "Chefe de TI")).andExpect(status().isNoContent());
        Evento apagou = ultimo();
        assertThat(apagou.acao()).isEqualTo("apagou o anexo");
        assertThat(apagou.quem()).isEqualTo("Rafael");
        assertThat(apagou.detalhe()).isEqualTo("erro na tela.pdf, enviado por Lúcia");
        assertThat(apagou.id()).isGreaterThan(anexou.id());
    }

    @Test
    void modoEdicaoContatoECalendario() throws Exception {
        String chave = chaveDeEdicao();
        assertThat(ultimo().acao()).isEqualTo("ligou o modo edição");
        assertThat(ultimo().quem()).isEqualTo("Magno");

        mvc.perform(como(post("/api/contatos/internos"), "Magno", "Técnico").header(EdicaoController.CABECALHO, chave)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("nome", "Recepção do Anexo", "setor", "Diretoria Obras - SEMOB", "ramal", "2410"))))
                .andExpect(status().isCreated());
        Evento contato = ultimo();
        assertThat(contato.tipo()).isEqualTo(Evento.CONTATO);
        assertThat(contato.objeto()).isEqualTo("Recepção do Anexo");
        assertThat(contato.detalhe()).isEqualTo("Diretoria Obras - SEMOB; ramal 2410");

        String marcada = mvc.perform(como(post("/api/calendario"), "Lúcia", "Triagem").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("titulo", "Impressora em manutenção", "tipo", "Aviso", "inicio", "2026-12-10"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat(ultimo().acao()).isEqualTo("marcou");
        assertThat(ultimo().detalhe()).isEqualTo("Aviso; dia 10/12/2026");
        String id = json.readTree(marcada).at("/marcacao/id").asText();
        mvc.perform(como(delete("/api/calendario/" + id), "Lúcia", "Triagem")).andExpect(status().isNoContent());
        assertThat(ultimo().acao()).isEqualTo("removeu a marcação");
        assertThat(ultimo().detalhe()).contains("marcada por Lúcia");

        mvc.perform(post("/api/edicao/sair").header(EdicaoController.CABECALHO, chave)).andExpect(status().isNoContent());
        assertThat(ultimo().acao()).isEqualTo("desligou o modo edição");
        // sair de novo com a mesma chave (já vencida) não registra outra vez
        long antes = ultimo().id();
        mvc.perform(post("/api/edicao/sair").header(EdicaoController.CABECALHO, chave)).andExpect(status().isNoContent());
        assertThat(ultimo().id()).isEqualTo(antes);
    }

    @Test
    void processoEditadoGuardaOQueMudou() throws Exception {
        String chave = chaveDeEdicao();
        Map<String, Object> pedido = Map.of("titulo", "Trocar toner", "conteudo", List.of(Map.of("tipo", "PARAGRAPH", "texto", "Abra a tampa.")));
        String corpo = mvc.perform(como(post("/api/processos"), "Magno", "Técnico").header(EdicaoController.CABECALHO, chave)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(pedido)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat(ultimo().acao()).isEqualTo("criou o processo");
        assertThat(ultimo().objeto()).isEqualTo("Trocar toner");

        String id = json.readTree(corpo).at("/processo/id").asText();
        Map<String, Object> editado = Map.of("titulo", "Trocar o toner", "tags", List.of("impressora"),
                "conteudo", List.of(Map.of("tipo", "PARAGRAPH", "texto", "Abra a tampa.")));
        mvc.perform(como(put("/api/processos/" + id), "Magno", "Técnico").header(EdicaoController.CABECALHO, chave)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(editado)))
                .andExpect(status().isOk());
        Evento e = ultimo();
        assertThat(e.acao()).isEqualTo("editou o processo");
        assertThat(e.detalhe()).isEqualTo("título: Trocar toner → Trocar o toner; tags: (vazio) → impressora; conteúdo alterado");
    }

    @Test
    void buscaFiltraPaginaECortaTextoLongo() {
        for (int i = 1; i <= 120; i++) trilha.registrar("Ana", "Técnico", Evento.CONTATO, "adicionou contato interno", "Contato " + i, null);
        trilha.registrar("Bia", "Triagem", Evento.CALENDARIO, "marcou", "Reunião", "x".repeat(2000));

        List<Evento> pagina1 = trilha.buscar(null, null, null);
        assertThat(pagina1).hasSize(Trilha.POR_PAGINA);
        assertThat(pagina1.get(0).objeto()).isEqualTo("Reunião");
        assertThat(pagina1.get(0).detalhe()).hasSize(Trilha.MAXIMO).endsWith("…");
        List<Evento> pagina2 = trilha.buscar(null, null, pagina1.get(pagina1.size() - 1).id());
        assertThat(pagina2).hasSize(21);

        assertThat(trilha.buscar(Evento.CALENDARIO, null, null)).extracting(Evento::quem).containsExactly("Bia");
        assertThat(trilha.buscar(null, "contato 12", null)).extracting(Evento::objeto).contains("Contato 12", "Contato 120");
        assertThat(trilha.buscar("inventado", null, null)).isEmpty();
        // sem pedido em andamento e sem nome: fica registrado como não identificado
        trilha.registrar(null, null, Evento.SESSAO, "entrou", "x", null);
        assertThat(trilha.buscar(Evento.SESSAO, null, null).get(0).quem()).isEqualTo("não identificado");
    }

    @Test
    void mudouEJuntar() {
        assertThat(Trilha.mudou("cargo", "Técnico", "Técnico")).isNull();
        assertThat(Trilha.mudou("cargo", "Técnico", "Chefe de TI")).isEqualTo("cargo: Técnico → Chefe de TI");
        assertThat(Trilha.mudou("e-mail", null, "a@b.gov.br")).isEqualTo("e-mail: (vazio) → a@b.gov.br");
        assertThat(Trilha.mudou("administrador", false, true)).isEqualTo("administrador: não → sim");
        assertThat(Trilha.juntar(null, "a", null, "b")).isEqualTo("a; b");
        assertThat(Trilha.juntar(null, null)).isNull();
    }
}

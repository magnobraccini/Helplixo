package helplixo.web.cadastro;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Cadastros no Helplixo Admin (fase 1, item 3): só administrador muda; desativar, nunca apagar; as telas recebem só os ativos. */
@SpringBootTest(properties = "helplixo.login.obrigatorio=true")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class CadastroTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Value("${helplixo.login.senha-inicial}")
    String senha;

    private String bearer(String usuario) throws Exception {
        String corpo = mvc.perform(post("/api/sessao/entrar").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("usuario", usuario, "senha", senha)))).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(corpo).get("chave").asText();
    }

    private ResultActions enviar(String quem, String rota, String lista, String nome) throws Exception {
        return mvc.perform(post("/api/admin/cadastros" + rota).header("Authorization", quem).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("lista", lista, "nome", nome))));
    }

    @Test
    void telasRecebemSoOsAtivosELocaisFixos() throws Exception {
        mvc.perform(get("/api/cadastros").header("Authorization", bearer("lucia")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.setores", hasItem("Protocolo - SEAD")))
                .andExpect(jsonPath("$.problemas", hasItem("Impressora")))
                .andExpect(jsonPath("$.locais", hasItem("Protocolo - SEAD")))
                .andExpect(jsonPath("$.locais", hasItem("Depósito da TI")))
                .andExpect(jsonPath("$.locais", hasItem("Assistência técnica")));
    }

    @Test
    void soAdministradorMuda() throws Exception {
        String lucia = bearer("lucia");
        mvc.perform(get("/api/admin/cadastros").header("Authorization", lucia)).andExpect(status().isForbidden());
        enviar(lucia, "", "setor", "Almoxarifado - SEAD").andExpect(status().isForbidden());
    }

    @Test
    void adicionarConfereFormatoERepetido() throws Exception {
        String admin = bearer("rafael");
        enviar(admin, "", "setor", "  Almoxarifado   - SEAD ").andExpect(status().isCreated()).andExpect(jsonPath("$.nome", is("Almoxarifado - SEAD")));
        mvc.perform(get("/api/chamados/opcoes").header("Authorization", admin)).andExpect(jsonPath("$.opcoes.setores", hasItem("Almoxarifado - SEAD")));
        enviar(admin, "", "setor", "Almoxarifado").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", containsString("formato Setor - Secretaria")));
        enviar(admin, "", "setor", "protocolo - sead").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("Já existe Protocolo - SEAD nesta lista.")));
        enviar(admin, "", "urgencia", "Para ontem").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", containsString("Escolha a lista")));
        mvc.perform(get("/api/admin/trilha").header("Authorization", admin).param("tipo", "cadastro"))
                .andExpect(jsonPath("$.eventos[0].acao", is("adicionou")))
                .andExpect(jsonPath("$.eventos[0].objeto", is("Almoxarifado - SEAD")))
                .andExpect(jsonPath("$.eventos[0].detalhe", is("Setores")));
    }

    @Test
    void desativarTiraDasSugestoesSemApagarEReativarDevolve() throws Exception {
        String admin = bearer("rafael");
        enviar(admin, "/desativar", "problema", "impressora").andExpect(status().isOk()).andExpect(jsonPath("$.ativo", is(false)));
        mvc.perform(get("/api/cadastros").header("Authorization", admin)).andExpect(jsonPath("$.problemas", not(hasItem("Impressora"))));
        mvc.perform(get("/api/admin/cadastros").header("Authorization", admin))
                .andExpect(jsonPath("$[1].lista", is("problema")))
                .andExpect(jsonPath("$[1].itens[?(@.nome == 'Impressora')].ativo", contains(false)));
        enviar(admin, "", "problema", "Impressora").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", containsString("desativado: reative-o")));
        enviar(admin, "/desativar", "problema", "Impressora").andExpect(status().isUnprocessableEntity());
        enviar(admin, "/reativar", "problema", "Impressora").andExpect(status().isOk());
        mvc.perform(get("/api/cadastros").header("Authorization", admin)).andExpect(jsonPath("$.problemas", hasItem("Impressora")));
    }

    @Test
    void sobraPeloMenosUmAtivoEmCadaLista() throws Exception {
        String admin = bearer("rafael");
        enviar(admin, "/desativar", "area", "Redes").andExpect(status().isOk());
        enviar(admin, "/desativar", "area", "Sistemas").andExpect(status().isOk());
        enviar(admin, "/desativar", "area", "Sup. Técnico").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("Precisa sobrar pelo menos um item ativo em Áreas.")));
        enviar(admin, "/desativar", "area", "Inexistente").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("Não encontrei Inexistente em Áreas.")));
    }
}

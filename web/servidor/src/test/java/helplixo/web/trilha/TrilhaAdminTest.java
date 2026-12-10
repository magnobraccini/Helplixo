package helplixo.web.trilha;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import helplixo.web.correio.Correio;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** A trilha no Helplixo Admin: só administrador lê; Admin e login ficam registrados com quem vem da sessão. */
@SpringBootTest(properties = "helplixo.login.obrigatorio=true")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class TrilhaAdminTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @MockitoBean
    Correio correio;

    @Value("${helplixo.login.senha-inicial}")
    String senha;

    private ResultActions entrar(String usuario, String s) throws Exception {
        return mvc.perform(post("/api/sessao/entrar").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("usuario", usuario, "senha", s))));
    }

    private String bearer(String usuario) throws Exception {
        String corpo = entrar(usuario, senha).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(corpo).get("chave").asText();
    }

    @Test
    void soAdministradorLeEAdminFicaRegistrado() throws Exception {
        mvc.perform(get("/api/admin/trilha")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/trilha").header("Authorization", bearer("lucia"))).andExpect(status().isForbidden());

        String admin = bearer("rafael");
        Map<String, Object> conta = new java.util.HashMap<>(Map.of("login", "joana.silva", "nome", "Joana Silva", "cargo", "Triagem",
                "administrador", false));
        mvc.perform(post("/api/admin/usuarios").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(conta))).andExpect(status().isCreated());
        conta.put("cargo", "Técnico");
        conta.put("email", "joana@prefeitura.exemplo");
        mvc.perform(put("/api/admin/usuarios/joana.silva").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(conta))).andExpect(status().isOk());

        mvc.perform(get("/api/admin/trilha").header("Authorization", admin).param("tipo", "usuario"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mais", is(false)))
                .andExpect(jsonPath("$.eventos[0].acao", is("editou o login")))
                .andExpect(jsonPath("$.eventos[0].quem", is("Rafael")))
                .andExpect(jsonPath("$.eventos[0].cargo", is("Chefe de TI")))
                .andExpect(jsonPath("$.eventos[0].objeto", is("joana.silva")))
                .andExpect(jsonPath("$.eventos[0].detalhe", is("cargo: Triagem → Técnico; e-mail: (vazio) → joana@prefeitura.exemplo")))
                .andExpect(jsonPath("$.eventos[1].acao", is("criou o login")))
                .andExpect(jsonPath("$.eventos[*].tipo", everyItem(is("usuario"))));

        // os logins também: quem entrou
        mvc.perform(get("/api/admin/trilha").header("Authorization", admin).param("tipo", "sessao"))
                .andExpect(jsonPath("$.eventos[*].objeto", hasItem("lucia")))
                .andExpect(jsonPath("$.eventos[*].acao", everyItem(is("entrou"))));
        // e não existe rota para apagar nem alterar
        mvc.perform(delete("/api/admin/trilha").header("Authorization", admin)).andExpect(status().is4xxClientError());
    }

    @Test
    void senhasErradasSeguidasFicamRegistradas() throws Exception {
        for (int i = 0; i < 5; i++) entrar("lucia", "errada-" + i).andExpect(status().is4xxClientError());
        mvc.perform(get("/api/admin/trilha").header("Authorization", bearer("rafael")).param("q", "bloqueado"))
                .andExpect(jsonPath("$.eventos[0].acao", is("login bloqueado por 1 minuto")))
                .andExpect(jsonPath("$.eventos[0].objeto", is("lucia")))
                .andExpect(jsonPath("$.eventos[0].quem", is("não identificado")))
                .andExpect(jsonPath("$.eventos[0].detalhe", containsString("5 senhas erradas")));
    }
}

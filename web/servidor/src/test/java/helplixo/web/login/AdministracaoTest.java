package helplixo.web.login;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import helplixo.web.correio.Correio;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Helplixo Admin: só administrador entra; criar, editar, redefinir senha, desativar e reativar; avisos por e-mail. */
@SpringBootTest(properties = "helplixo.login.obrigatorio=true")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class AdministracaoTest {

    private static final String SENHA = "senha-do-teste-unitario";

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @MockitoBean
    Correio correio;

    private ResultActions entrar(String usuario, String senha) throws Exception {
        return mvc.perform(post("/api/sessao/entrar").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("usuario", usuario, "senha", senha))));
    }

    private String chave(String usuario, String senha) throws Exception {
        String corpo = entrar(usuario, senha).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(corpo).get("chave").asText();
    }

    private static String bearer(String chave) {
        return "Bearer " + chave;
    }

    private static Map<String, Object> conta(String login, String nome, String cargo, String email, boolean admin) {
        Map<String, Object> m = new HashMap<>();
        m.put("login", login);
        m.put("nome", nome);
        m.put("cargo", cargo);
        m.put("email", email);
        m.put("administrador", admin);
        return m;
    }

    @Test
    void soAdministradorEntraNoHelplixoAdmin() throws Exception {
        mvc.perform(get("/api/admin/usuarios")).andExpect(status().isUnauthorized());
        // Lúcia tem login, mas não é administradora: mesmo com o app, recebe 403
        mvc.perform(get("/api/admin/usuarios").header("Authorization", bearer(chave("lucia", SENHA))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.erros[0]", is("Este login não tem acesso ao Helplixo Admin.")));
        // a sessão diz se é administrador (a tela do Admin usa isto para mostrar o aviso)
        mvc.perform(get("/api/sessao").header("Authorization", bearer(chave("rafael", SENHA))))
                .andExpect(jsonPath("$.administrador", is(true)));
        mvc.perform(get("/api/admin/usuarios").header("Authorization", bearer(chave("rafael", SENHA))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()", is(4)))
                .andExpect(jsonPath("$[?(@.login == 'rafael')].administrador", hasItem(true)))
                .andExpect(jsonPath("$[0].hash").doesNotExist());
    }

    @Test
    void loginNovoEntraComSenhaTemporariaESoUsaOSistemaDepoisDeTrocar() throws Exception {
        String admin = chave("rafael", SENHA);
        String corpo = mvc.perform(post("/api/admin/usuarios").header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(conta("Joana.Silva", "Joana Silva", "Triagem", "joana@prefeitura.exemplo", false))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.conta.login", is("joana.silva")))
                .andExpect(jsonPath("$.conta.senhaTemporaria", is(true)))
                .andReturn().getResponse().getContentAsString();
        String temporaria = json.readTree(corpo).get("senhaTemporaria").asText();
        verify(correio).enviar(eq("joana@prefeitura.exemplo"), eq("Sua conta no Helplixo foi criada"), contains("joana.silva"));
        verify(correio, never()).enviar(anyString(), anyString(), contains(temporaria)); // a senha nunca vai por e-mail

        String joana = chave("joana.silva", temporaria);
        mvc.perform(get("/api/sessao").header("Authorization", bearer(joana))).andExpect(jsonPath("$.trocarSenha", is(true)));
        mvc.perform(get("/api/chamados").header("Authorization", bearer(joana)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.erros[0]", is("Troque a senha temporária antes de continuar.")));
        mvc.perform(post("/api/sessao/senha").header("Authorization", bearer(joana)).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("atual", temporaria, "nova", "senha-da-joana"))))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/chamados").header("Authorization", bearer(joana))).andExpect(status().isOk());
        verify(correio).enviar(eq("joana@prefeitura.exemplo"), eq("Sua senha foi trocada"), anyString());
    }

    @Test
    void redefinirSenhaEncerraAsSessoesEAvisaPorEmail() throws Exception {
        String admin = chave("rafael", SENHA);
        String magnoAntes = chave("magno", SENHA);
        String corpo = mvc.perform(post("/api/admin/usuarios/magno/senha").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String temporaria = json.readTree(corpo).get("senhaTemporaria").asText();
        org.assertj.core.api.Assertions.assertThat(temporaria).matches("[a-z2-9]{4}-[a-z2-9]{4}-[a-z2-9]{4}");

        mvc.perform(get("/api/chamados").header("Authorization", bearer(magnoAntes))).andExpect(status().isUnauthorized());
        entrar("magno", SENHA).andExpect(status().isUnauthorized());
        entrar("magno", temporaria).andExpect(status().isOk()).andExpect(jsonPath("$.usuario.trocarSenha", is(true)));
        verify(correio).enviar(eq("magno@prefeitura.exemplo"), eq("Sua senha foi redefinida"), anyString());
    }

    @Test
    void desativarNaoApagaENaoDeixaEntrarReativarDevolveOAcesso() throws Exception {
        String admin = chave("rafael", SENHA);
        String diego = chave("diego", SENHA);
        mvc.perform(post("/api/admin/usuarios/diego/desativar").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ativo", is(false)));
        mvc.perform(get("/api/chamados").header("Authorization", bearer(diego))).andExpect(status().isUnauthorized());
        // a mesma mensagem de senha errada: não revela que o login existe
        entrar("diego", SENHA).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.erros[0]", is("Usuário ou senha incorretos.")));
        mvc.perform(get("/api/usuarios/tecnicos").header("Authorization", bearer(admin))).andExpect(jsonPath("$", not(hasItem("Diego"))));
        // continua na lista (histórico), só desativado
        mvc.perform(get("/api/admin/usuarios").header("Authorization", bearer(admin))).andExpect(jsonPath("$.length()", is(4)));

        mvc.perform(post("/api/admin/usuarios/diego/reativar").header("Authorization", bearer(admin))).andExpect(jsonPath("$.ativo", is(true)));
        entrar("diego", SENHA).andExpect(status().isOk());
        verify(correio).enviar(eq("diego@prefeitura.exemplo"), eq("Seu login foi desativado"), anyString());
        verify(correio).enviar(eq("diego@prefeitura.exemplo"), eq("Seu login foi reativado"), anyString());
    }

    @Test
    void editarTrocaDadosEDaPermissaoDeAdministrador() throws Exception {
        String admin = chave("rafael", SENHA);
        mvc.perform(put("/api/admin/usuarios/magno").header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(conta("magno", "Magno C.", "Chefe de TI", "magno@prefeitura.exemplo", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nome", is("Magno C.")))
                .andExpect(jsonPath("$.administrador", is(true)));
        mvc.perform(get("/api/admin/usuarios").header("Authorization", bearer(chave("magno", SENHA)))).andExpect(status().isOk());
    }

    @Test
    void regrasQueProtegemOAcesso() throws Exception {
        String admin = chave("rafael", SENHA);
        mvc.perform(post("/api/admin/usuarios/rafael/desativar").header("Authorization", bearer(admin)))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.erros[0]", is("Você não pode desativar o seu próprio login.")));
        mvc.perform(put("/api/admin/usuarios/rafael").header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(conta("rafael", "Rafael", "Chefe de TI", null, false))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("Você não pode tirar a sua própria permissão de administrador.")));
        mvc.perform(post("/api/admin/usuarios").header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(conta("lucia", "Outra Lúcia", "Triagem", null, false))))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.erros[0]", containsString("Já existe o login lucia")));
        mvc.perform(post("/api/admin/usuarios").header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(conta("1x", "", "Gerente", "sem-arroba", false))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros.length()", is(4)));
        mvc.perform(post("/api/admin/usuarios/ninguem/senha").header("Authorization", bearer(admin))).andExpect(status().isNotFound());
    }
}

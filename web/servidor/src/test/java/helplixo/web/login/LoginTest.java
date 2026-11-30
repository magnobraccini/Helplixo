package helplixo.web.login;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Login ligado: sem sessão só passam /api/saude e /api/sessao/entrar; com sessão, quem faz vem dela. */
@SpringBootTest(properties = "helplixo.login.obrigatorio=true")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class LoginTest {

    @TestConfiguration
    static class RelogioFixo {
        @Bean
        @Primary
        Clock relogioDeTeste() {
            ZoneId zona = ZoneId.systemDefault();
            return Clock.fixed(LocalDateTime.of(2026, 11, 26, 10, 0).atZone(zona).toInstant(), zona);
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    private ResultActions entrar(String usuario, String senha) throws Exception {
        return mvc.perform(post("/api/sessao/entrar").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("usuario", usuario, "senha", senha))));
    }

    private String chaveDe(String usuario) throws Exception {
        String corpo = entrar(usuario, "senha-do-teste-unitario").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(corpo).get("chave").asText();
    }

    @Test
    void semSessaoSoPassaSaudeEEntrar() throws Exception {
        mvc.perform(get("/api/saude")).andExpect(status().isOk());
        mvc.perform(get("/api/chamados")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.erros[0]", is("Entre com seu usuário e senha.")));
        mvc.perform(get("/api/chamados").header("Authorization", "Bearer inventada")).andExpect(status().isUnauthorized());
    }

    @Test
    void entraComUsuarioESenhaSemDiferenciarMaiusculasNoUsuario() throws Exception {
        entrar("Lucia", "senha-do-teste-unitario")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usuario.nome", is("Lúcia")))
                .andExpect(jsonPath("$.usuario.cargo", is("Triagem")));
        String chave = chaveDe("rafael");
        mvc.perform(get("/api/sessao").header("Authorization", "Bearer " + chave)).andExpect(jsonPath("$.cargo", is("Chefe de TI")));
        mvc.perform(get("/api/chamados").header("Authorization", "Bearer " + chave)).andExpect(status().isOk());
        mvc.perform(get("/api/usuarios/tecnicos").header("Authorization", "Bearer " + chave)).andExpect(jsonPath("$", contains("Diego", "Magno", "Rafael")));
    }

    @Test
    void senhaErradaEUsuarioInexistenteDaoAMesmaMensagemE5ErrosFazemEsperar() throws Exception {
        entrar("lucia", "errada").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.erros[0]", is("Usuário ou senha incorretos.")));
        entrar("ninguem", "x").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.erros[0]", is("Usuário ou senha incorretos.")));
        for (int i = 0; i < 3; i++) entrar("lucia", "errada");
        entrar("lucia", "errada").andExpect(jsonPath("$.erros[0]", is("Usuário ou senha incorretos. Foram 5 erros seguidos: espere 1 minuto.")));
        entrar("lucia", "senha-do-teste-unitario").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("Muitas tentativas erradas. Tente de novo em 60 segundos.")));
    }

    @Test
    void oCargoVemDaSessaoENaoDoCabecalho() throws Exception {
        // A Triagem tenta se passar por Técnico mexendo no cabeçalho: o servidor usa o cargo da sessão.
        String chave = chaveDe("lucia");
        mvc.perform(post("/api/chamados/177457/assumir").header("Authorization", "Bearer " + chave)
                        .header("X-Cargo", "Técnico").header("X-Usuario", "Magno"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("O perfil Triagem não assume chamados.")));
        String magno = chaveDe("magno");
        mvc.perform(post("/api/chamados/177457/assumir").header("Authorization", "Bearer " + magno).header("X-Usuario", "Rafael"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tecnico", is("Magno")));
    }

    @Test
    void sairEncerraASessaoETrocarSenhaFunciona() throws Exception {
        String chave = chaveDe("diego");
        mvc.perform(post("/api/sessao/senha").header("Authorization", "Bearer " + chave).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"atual\":\"senha-do-teste-unitario\",\"nova\":\"curta\"}"))
                .andExpect(jsonPath("$.erros[0]", is("A senha nova precisa de pelo menos 8 letras.")));
        mvc.perform(post("/api/sessao/senha").header("Authorization", "Bearer " + chave).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"atual\":\"senha-do-teste-unitario\",\"nova\":\"outra-senha-ficticia\"}"))
                .andExpect(status().isNoContent());
        entrar("diego", "senha-do-teste-unitario").andExpect(status().isUnauthorized());
        entrar("diego", "outra-senha-ficticia").andExpect(status().isOk());

        mvc.perform(post("/api/sessao/sair").header("Authorization", "Bearer " + chave)).andExpect(status().isNoContent());
        mvc.perform(get("/api/sessao").header("Authorization", "Bearer " + chave)).andExpect(status().isUnauthorized());
    }
}

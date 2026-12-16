package helplixo.web.processo;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

/** Histórico de processos por pessoa: cada login vê só o que ele mesmo abriu, do mais recente para o mais antigo. */
@SpringBootTest(properties = "helplixo.login.obrigatorio=true")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class HistoricoProcessosTest {

    private static final String PRIMEIRO = "20000000-0000-0000-0000-000000000001";
    private static final String SEGUNDO = "20000000-0000-0000-0000-000000000002";

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    private String chaveDe(String usuario) throws Exception {
        String corpo = mvc.perform(post("/api/sessao/entrar").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("usuario", usuario, "senha", "senha-do-teste-unitario"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(corpo).get("chave").asText();
    }

    @Test
    void cadaPessoaVeSoOQueAbriuDoMaisRecenteParaOMaisAntigo() throws Exception {
        String magno = chaveDe("magno");
        String diego = chaveDe("diego");
        mvc.perform(post("/api/processos/" + PRIMEIRO + "/aberto").header("Authorization", magno)).andExpect(status().isNoContent());
        Thread.sleep(5); // horas diferentes
        mvc.perform(post("/api/processos/" + SEGUNDO + "/aberto").header("Authorization", magno)).andExpect(status().isNoContent());
        Thread.sleep(5);
        mvc.perform(post("/api/processos/" + PRIMEIRO + "/aberto").header("Authorization", magno)).andExpect(status().isNoContent());

        mvc.perform(get("/api/processos/recentes").header("Authorization", magno))
                .andExpect(jsonPath("$[*].id", contains(PRIMEIRO, SEGUNDO)));
        mvc.perform(get("/api/processos/recentes").header("Authorization", diego)).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void processoQueNaoExisteNaoEntraNoHistorico() throws Exception {
        String magno = chaveDe("magno");
        mvc.perform(post("/api/processos/00000000-0000-0000-0000-000000000000/aberto").header("Authorization", magno)).andExpect(status().isNotFound());
        mvc.perform(get("/api/processos/recentes").header("Authorization", magno)).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void semLoginNaoHaHistorico() throws Exception {
        mvc.perform(get("/api/processos/recentes")).andExpect(status().isUnauthorized());
    }
}

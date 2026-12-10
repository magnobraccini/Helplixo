package helplixo.web.chamado;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import helplixo.web.Cargos;
import helplixo.web.inventario.InventarioController;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Assumir chamado e escolher/trocar técnico. */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ChamadoAtribuicaoTest {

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

    private ResultActions como(MockHttpServletRequestBuilder r, String usuario, String cargo) throws Exception {
        if (usuario != null) r.header(InventarioController.CABECALHO_USUARIO, usuario);
        if (cargo != null) r.header(Cargos.CABECALHO, cargo);
        return mvc.perform(r);
    }

    private ResultActions trocar(String numero, String tecnico, String usuario, String cargo) throws Exception {
        String corpo = tecnico == null ? "{\"tecnico\":null}" : "{\"tecnico\":\"" + tecnico + "\"}";
        return como(put("/api/chamados/" + numero + "/tecnico").contentType(MediaType.APPLICATION_JSON).content(corpo), usuario, cargo);
    }

    @Test
    void tecnicoAssumeChamadoAberto() throws Exception {
        como(post("/api/chamados/177457/assumir"), "Magno", "Técnico")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("Em andamento")))
                .andExpect(jsonPath("$.tecnico", is("Magno")))
                .andExpect(jsonPath("$.andamento[-1].texto", is("Assumiu o chamado.")))
                .andExpect(jsonPath("$.andamento[-1].tecnico", is("Magno")))
                .andExpect(jsonPath("$.andamento[-1].em", is("2026-11-26T10:00:00")));
        mvc.perform(get("/api/chamados/177457")).andExpect(jsonPath("$.status", is("Em andamento")));
    }

    @Test
    void soAssumeAbertoESoTecnicoOuChefe() throws Exception {
        como(post("/api/chamados/177452/assumir"), "Magno", "Técnico")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("Só dá para assumir um chamado Aberto. Este está em andamento.")));
        como(post("/api/chamados/177457/assumir"), "Lúcia", "Triagem")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("O perfil Triagem não assume chamados.")));
        como(post("/api/chamados/177457/assumir"), null, null)
                .andExpect(jsonPath("$.erros[0]", is("Informe quem está fazendo (nome e cargo).")));
    }

    @Test
    void chefeTrocaOTecnicoEFicaNoAndamento() throws Exception {
        trocar("177457", "Magno", "Rafael", "Chefe de TI")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tecnico", is("Magno")))
                .andExpect(jsonPath("$.status", is("Aberto")))
                .andExpect(jsonPath("$.andamento[-1].texto", is("Técnico: Diego → Magno.")))
                .andExpect(jsonPath("$.andamento[-1].tecnico", is("Rafael")));
        trocar("177457", "", "Rafael", "Chefe de TI")
                .andExpect(jsonPath("$.tecnico", nullValue()))
                .andExpect(jsonPath("$.andamento[-1].texto", is("Técnico: Magno → ninguém.")));
    }

    @Test
    void trocarParaOMesmoNaoMudaNada() throws Exception {
        trocar("177457", "Diego", "Magno", "Técnico")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.andamento.length()", is(0)));
    }

    @Test
    void triagemNaoTrocaEFechadoNaoTroca() throws Exception {
        trocar("177457", "Magno", "Lúcia", "Triagem")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("O perfil Triagem não escolhe o técnico.")));
        trocar("177436", "Diego", "Magno", "Técnico")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", containsString("O chamado está fechado")));
    }
}

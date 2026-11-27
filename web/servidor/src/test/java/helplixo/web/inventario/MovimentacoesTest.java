package helplixo.web.inventario;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

/** A aba Movimentações (GET /api/inventario/movimentacoes) e a movimentação junto do fechamento do chamado. */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class MovimentacoesTest {

    /** "Hoje" nos testes: quinta, 26/11/2026, 10h. */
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

    private ResultActions resultado(String numero, String status, String anotacao, String movimentacao) throws Exception {
        String corpo = "{\"status\":\"" + status + "\",\"anotacao\":\"" + anotacao + "\",\"quando\":\"2026-11-26T09:50\",\"tecnico\":\"Diego\""
                + (movimentacao == null ? "" : ",\"movimentacao\":" + movimentacao) + "}";
        return mvc.perform(post("/api/chamados/" + numero + "/resultado").contentType(MediaType.APPLICATION_JSON).content(corpo));
    }

    @Test
    void semDatasMostraOsUltimos30DiasDoMaisNovoParaOMaisAntigo() throws Exception {
        mvc.perform(get("/api/inventario/movimentacoes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[*].movimentacao.nSemin", contains("IM04", "EC775", "MN11", "MN15")))
                .andExpect(jsonPath("$[0].item", is("Impressora HP LaserJet Pro M428")))
                .andExpect(jsonPath("$[0].movimentacao.chamado", is("177456")));
    }

    @Test
    void periodoEBuscaSemAcento() throws Exception {
        mvc.perform(get("/api/inventario/movimentacoes?de=2026-10-01&ate=2026-10-31"))
                .andExpect(jsonPath("$[*].movimentacao.nSemin", contains("NB02")));
        mvc.perform(get("/api/inventario/movimentacoes?q=deposito"))
                .andExpect(jsonPath("$[*].movimentacao.nSemin", contains("EC775", "MN15")));
        mvc.perform(get("/api/inventario/movimentacoes?de=2026-11-30&ate=2026-11-01")).andExpect(status().isBadRequest());
    }

    @Test
    void fecharComMovimentacaoMudaOLocalELigaAoChamado() throws Exception {
        resultado("177455", "Fechado", "Troquei o computador por um da reserva.",
                "{\"nSemin\":\"ec500\",\"destino\":\"Depósito da TI\",\"motivo\":\"Recolhido para formatar\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chamado.status", is("Fechado")));
        mvc.perform(get("/api/inventario/EC500")).andExpect(jsonPath("$.maquina.local", is("Depósito da TI")));
        mvc.perform(get("/api/inventario/movimentacoes?q=formatar"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].movimentacao.chamado", is("177455")))
                .andExpect(jsonPath("$[0].movimentacao.tecnico", is("Diego")))
                .andExpect(jsonPath("$[0].movimentacao.quando", is("2026-11-26T09:50:00")));
    }

    @Test
    void movimentacaoErradaNaoGravaNadaNemOChamado() throws Exception {
        resultado("177455", "Fechado", "Troquei o computador por um da reserva.", "{\"nSemin\":\"ZZ99\",\"destino\":\"\",\"motivo\":\"\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", hasItems("A máquina ZZ99 não está no inventário.", "Informe o motivo da movimentação.", "Escolha para onde ela foi.")));
        mvc.perform(get("/api/chamados/177455")).andExpect(jsonPath("$.status", is("Aberto")));

        resultado("177455", "Em andamento", "", "{\"nSemin\":\"EC500\",\"destino\":\"Recursos Humanos - SEAD\",\"motivo\":\"x\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", hasItem("O destino é o mesmo lugar de onde a máquina saiu.")));
        mvc.perform(get("/api/inventario/movimentacoes?q=EC500")).andExpect(jsonPath("$", hasSize(0)));
    }
}

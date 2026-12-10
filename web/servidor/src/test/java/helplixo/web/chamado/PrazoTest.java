package helplixo.web.chamado;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import helplixo.web.Cargos;
import helplixo.web.inventario.InventarioController;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.function.Predicate;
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

/** Prazo (SLA) por urgência: expediente, pausa "Aguardando solicitante" e avisos do sino. Agora = quinta, 26/11/2026, 10h. */
@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class PrazoTest {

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
    ResultadoPrazoRepositorio resultados;

    @Autowired
    PrazoServico prazos;

    private static final Predicate<LocalDate> SEM_FERIADO = d -> false;

    private ResultActions como(MockHttpServletRequestBuilder r, String usuario, String cargo) throws Exception {
        if (usuario != null) r.header(InventarioController.CABECALHO_USUARIO, usuario);
        if (cargo != null) r.header(Cargos.CABECALHO, cargo);
        return mvc.perform(r);
    }

    private ResultActions pausar(String numero, String motivo, String usuario, String cargo) throws Exception {
        return como(post("/api/chamados/" + numero + "/pausa").contentType(MediaType.APPLICATION_JSON)
                .content("{\"motivo\":\"" + motivo + "\"}"), usuario, cargo);
    }

    // ---------- o relógio do expediente ----------

    @Test
    void expedienteSoContaDeSegundaASextaDas8As14() {
        // sexta 13h → segunda 9h: 1 h na sexta + 1 h na segunda
        assertThat(Expediente.minutos(LocalDateTime.of(2026, 11, 27, 13, 0), LocalDateTime.of(2026, 11, 30, 9, 0), SEM_FERIADO)).isEqualTo(120);
        // fora do expediente não conta
        assertThat(Expediente.minutos(LocalDateTime.of(2026, 11, 26, 15, 0), LocalDateTime.of(2026, 11, 27, 7, 0), SEM_FERIADO)).isZero();
        // aberto sexta às 15h com 30 min: vence segunda às 8h30
        assertThat(Expediente.somar(LocalDateTime.of(2026, 11, 27, 15, 0), 30, SEM_FERIADO)).isEqualTo(LocalDateTime.of(2026, 11, 30, 8, 30));
    }

    @Test
    void feriadoNaoConta() {
        Predicate<LocalDate> consciencia = d -> d.equals(LocalDate.of(2026, 11, 20)); // sexta
        assertThat(Expediente.minutos(LocalDateTime.of(2026, 11, 19, 13, 0), LocalDateTime.of(2026, 11, 23, 9, 0), consciencia)).isEqualTo(120);
        assertThat(Expediente.somar(LocalDateTime.of(2026, 11, 19, 13, 30), 60, consciencia)).isEqualTo(LocalDateTime.of(2026, 11, 23, 8, 30));
    }

    @Test
    void pausaDescontaDoRelogio() {
        LocalDateTime abertura = LocalDateTime.of(2026, 11, 26, 8, 0);
        Chamado c = new Chamado("1", "", "Protocolo - SEAD", "Fulana", "", "Outro", "Teste.", "", "Diego", "Redes",
                StatusChamado.EM_ANDAMENTO, "Alta", "Defeito", false, abertura, List.of(), null, "");
        var pausa = new Pausa("1", LocalDateTime.of(2026, 11, 26, 9, 0), LocalDateTime.of(2026, 11, 26, 10, 0), "Esperando", "Diego", "Diego");
        Prazo p = PrazoServico.calcular(c, List.of(pausa), SEM_FERIADO, LocalDateTime.of(2026, 11, 26, 11, 0));
        // 3 h corridas - 1 h de pausa = 2 h usadas de 4 h
        assertThat(p.restante()).isEqualTo(120);
        assertThat(p.situacao()).isEqualTo("no prazo");
        assertThat(p.venceEm()).isEqualTo(LocalDateTime.of(2026, 11, 26, 13, 0));
        // sem pausa, falta 1 h: "vence logo"
        assertThat(PrazoServico.calcular(c, List.of(), SEM_FERIADO, LocalDateTime.of(2026, 11, 26, 11, 0)).situacao()).isEqualTo("vence logo");
    }

    @Test
    void duracaoEmHorasDeExpediente() {
        assertThat(PrazoServico.duracao(45)).isEqualTo("45 min");
        assertThat(PrazoServico.duracao(120)).isEqualTo("2h");
        assertThat(PrazoServico.duracao(130)).isEqualTo("2h10");
        assertThat(PrazoServico.duracao(360)).isEqualTo("1 dia útil");
        assertThat(PrazoServico.duracao(3774)).isEqualTo("10 dias úteis e 2h");
    }

    // ---------- na API ----------

    @Test
    void chamadosVemComOPrazo() throws Exception {
        // 177452: Urgente (2 h), aberto 25/11 às 7h16 → 6 h no dia 25 + 2 h hoje = 8 h usadas
        mvc.perform(get("/api/chamados/177452"))
                .andExpect(jsonPath("$.prazo.minutos", is(120)))
                .andExpect(jsonPath("$.prazo.restante", is(-360)))
                .andExpect(jsonPath("$.prazo.situacao", is("atrasado")));
        // 177448: Baixa (5 dias úteis), aberto 24/11 às 11h38 → vence terça, 01/12, às 11h38
        mvc.perform(get("/api/chamados/177448"))
                .andExpect(jsonPath("$.prazo.situacao", is("no prazo")))
                .andExpect(jsonPath("$.prazo.venceEm", is("2026-12-01T11:38:00")));
        mvc.perform(get("/api/chamados").param("de", "2026-11-01").param("ate", "2026-11-30"))
                .andExpect(jsonPath("$[0].prazo.situacao").exists());
    }

    @Test
    void pausarERetomar() throws Exception {
        pausar("177448", "O usuário vai trazer o aparelho amanhã.", "Diego", "Técnico")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.prazo.situacao", is("pausado")))
                .andExpect(jsonPath("$.prazo.pausa.motivo", is("O usuário vai trazer o aparelho amanhã.")))
                .andExpect(jsonPath("$.andamento[-1].texto", containsString("Aguardando solicitante")));
        pausar("177448", "De novo, por engano.", "Diego", "Técnico")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("O prazo deste chamado já está pausado.")));
        // outro técnico não retoma; o Chefe de TI sim
        como(post("/api/chamados/177448/retomar"), "Magno", "Técnico")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", containsString("Só o técnico do chamado ou o Chefe de TI")));
        como(post("/api/chamados/177448/retomar"), "Rafael", "Chefe de TI")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.prazo.situacao", is("no prazo")))
                .andExpect(jsonPath("$.prazo.pausa", nullValue()))
                .andExpect(jsonPath("$.andamento[-1].texto", containsString("Prazo retomado")));
    }

    @Test
    void pausaPedeMotivoEQuemPode() throws Exception {
        pausar("177448", "", "Diego", "Técnico")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", containsString("Escreva o motivo")));
        pausar("177448", "Esperando o usuário.", "Lúcia", "Triagem")
                .andExpect(status().isUnprocessableEntity());
        como(post("/api/chamados/177448/retomar"), "Diego", "Técnico")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("O prazo deste chamado não está pausado.")));
    }

    @Test
    void fecharEncerraAPausa() throws Exception {
        pausar("177448", "Esperando o usuário responder.", "Diego", "Técnico").andExpect(status().isOk());
        mvc.perform(post("/api/chamados/177448/resultado").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"Fechado\",\"anotacao\":\"Ramal trocado e testado.\",\"quando\":\"2026-11-26T09:55\",\"tecnico\":\"Diego\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chamado.prazo.situacao", is("cumprido")));
        como(post("/api/chamados/177448/retomar"), "Diego", "Técnico")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("O prazo deste chamado não está pausado.")));
    }

    @Test
    void fecharGravaOResultadoEReabrirApaga() throws Exception {
        assertThat(resultados.todos()).extracting(ResultadoPrazo::numero).doesNotContain("177448");
        mvc.perform(post("/api/chamados/177448/resultado").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"Fechado\",\"anotacao\":\"Ramal trocado e testado.\",\"quando\":\"2026-11-26T09:55\",\"tecnico\":\"Diego\"}"))
                .andExpect(status().isOk());
        // Baixa (30 h); de 24/11 11h38 a 26/11 9h55: 2h22 + 6h + 1h55 = 617 min usados
        assertThat(resultados.todos()).filteredOn(r -> r.numero().equals("177448")).singleElement().satisfies(r -> {
            assertThat(r.urgencia()).isEqualTo("Baixa");
            assertThat(r.prazoMinutos()).isEqualTo(1800);
            assertThat(r.usadosMinutos()).isEqualTo(617);
            assertThat(r.noPrazo()).isTrue();
            assertThat(r.fechadoEm()).isEqualTo(LocalDateTime.of(2026, 11, 26, 9, 55));
        });
        // fechado sem resultado (ex.: antes desta versão): a subida completa
        resultados.apagar("177448");
        prazos.completarResultados();
        assertThat(resultados.todos()).extracting(ResultadoPrazo::numero).contains("177448");
        mvc.perform(post("/api/chamados/177448/resultado").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"Em andamento\",\"anotacao\":\"Voltou a falhar.\",\"quando\":\"2026-11-26T09:58\",\"tecnico\":\"Diego\"}"))
                .andExpect(status().isOk());
        assertThat(resultados.todos()).extracting(ResultadoPrazo::numero).doesNotContain("177448");
    }

    @Test
    void sinoAvisaOTecnicoDoChamadoEOChefe() throws Exception {
        como(get("/api/chamados/avisos-prazo"), "Magno", "Técnico")
                .andExpect(jsonPath("$[*].numero", hasItem("177452")))
                .andExpect(jsonPath("$[0].texto", containsString("está atrasado 1 dia útil")));
        como(get("/api/chamados/avisos-prazo"), "Diego", "Técnico")
                .andExpect(jsonPath("$[*].numero", not(hasItem("177452"))));
        como(get("/api/chamados/avisos-prazo"), "Rafael", "Chefe de TI")
                .andExpect(jsonPath("$[*].numero", hasItem("177452")));
        como(get("/api/chamados/avisos-prazo"), "Lúcia", "Triagem")
                .andExpect(jsonPath("$.length()", is(0)));
        // pausado não avisa
        como(post("/api/chamados/177452/pausa").contentType(MediaType.APPLICATION_JSON).content("{\"motivo\":\"Esperando o certificado novo.\"}"),
                "Magno", "Técnico").andExpect(status().isOk());
        como(get("/api/chamados/avisos-prazo"), "Magno", "Técnico")
                .andExpect(jsonPath("$[*].numero", not(hasItem("177452"))));
    }
}

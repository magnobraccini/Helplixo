package helplixo.web;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import helplixo.web.inventario.InventarioController;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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

/**
 * O que alguém pode tentar para quebrar o sistema (de propósito ou sem querer) e o que o servidor responde.
 * Toda resposta de erro vem no formato {"erros": [...]}, em português e sem detalhes internos.
 */
@SpringBootTest(properties = "helplixo.limites.json-kb=64")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ProtecoesTest {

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

    @Test
    void respostasLevamOsCabecalhosDeProtecao() throws Exception {
        mvc.perform(get("/api/saude"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "same-origin"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Content-Security-Policy", startsWith("default-src 'none'")));
        // as telas recebem a política delas (scripts só do próprio endereço), mesmo quando a página não existe
        mvc.perform(get("/qualquer.html"))
                .andExpect(header().string("Content-Security-Policy", startsWith("default-src 'self'; script-src 'self'")))
                .andExpect(header().doesNotExist("Cache-Control"));
    }

    @Test
    void textoGiganteEhRecusadoAntesDeChegarNasRegras() throws Exception {
        String enorme = "{\"tecnico\":\"" + "a".repeat(70 * 1024) + "\"}";
        mvc.perform(post("/api/chamados/177457/resultado").contentType(MediaType.APPLICATION_JSON).content(enorme))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.erros[0]", is("O texto enviado é grande demais.")));
    }

    @Test
    void enderecoInexistenteEValorEmFormatoErradoViramErrosLegiveis() throws Exception {
        mvc.perform(get("/api/nada-aqui")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erros[0]", is("Endereço não encontrado.")));
        mvc.perform(get("/api/chamados").param("de", "ontem")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erros[0]", is("O valor de \"de\" está num formato inválido.")));
        mvc.perform(get("/api/chamados/999999")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erros[0]", is("Chamado 999999 não encontrado.")));
        mvc.perform(delete("/api/chamados")).andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.erros", hasSize(1)));
        mvc.perform(post("/api/chamados/177457/resultado").contentType(MediaType.TEXT_PLAIN).content("fechar"))
                .andExpect(status().isUnsupportedMediaType());
        mvc.perform(post("/api/chamados/177457/resultado").contentType(MediaType.APPLICATION_JSON).content("{\"status\": "))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anotacaoMuitoLongaRecebeMensagemComOLimite() throws Exception {
        String corpo = "{\"status\":\"Em andamento\",\"anotacao\":\"" + "x".repeat(Limites.LONGO + 1)
                + "\",\"quando\":\"2026-11-26T09:30\",\"tecnico\":\"Magno\"}";
        mvc.perform(post("/api/chamados/177457/resultado").contentType(MediaType.APPLICATION_JSON).content(corpo))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", hasItem("A anotação passa do limite de 4000 letras (tem 4001).")));
    }

    @Test
    void doisTecnicosAssumindoOMesmoChamadoAoMesmoTempo() throws Exception {
        Callable<Integer> assumir = () -> mvc.perform(post("/api/chamados/177457/assumir")
                .header(InventarioController.CABECALHO_USUARIO, Thread.currentThread().getName().endsWith("1") ? "Magno" : "Diego")
                .header(Cargos.CABECALHO, "Técnico")).andReturn().getResponse().getStatus();
        List<Integer> codigos = new ArrayList<>();
        try (var dois = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> f = dois.invokeAll(List.of(assumir, assumir));
            for (var r : f) codigos.add(r.get());
        }
        // um assume; o outro relê o chamado (já Em andamento) e recebe a explicação, sem apagar nada
        assertEquals(List.of(200, 422), codigos.stream().sorted().toList());
        mvc.perform(get("/api/chamados/177457"))
                .andExpect(jsonPath("$.andamento[?(@.texto == 'Assumiu o chamado.')]", hasSize(1)));
    }
}

package helplixo.web.chamado;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import helplixo.web.Cargos;
import helplixo.web.edicao.EdicaoController;
import helplixo.web.inventario.InventarioController;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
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

/** Registro de chamado novo: POST /api/chamados e GET /api/chamados/opcoes. */
@SpringBootTest(properties = "helplixo.edicao.senha=senha-do-teste-unitario")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ChamadoRegistroTest {

    /** "Hoje" nos testes: quinta, 26/11/2026, 10h. */
    @TestConfiguration
    static class RelogioFixo {
        @Bean
        @Primary
        Clock relogioDeTeste() {
            ZoneId zona = ZoneId.systemDefault();
            return Clock.fixed(LocalDateTime.of(2026, 11, 26, 10, 0, 37).atZone(zona).toInstant(), zona);
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    private Map<String, Object> pedidoValido() {
        Map<String, Object> p = new HashMap<>();
        p.put("nSemin", "nb02");
        p.put("semMaquina", false);
        p.put("setor", "Protocolo - SEAD");
        p.put("contato", " Carla Mendes ");
        p.put("email", "carla.mendes@exemplo.gov.br");
        p.put("problema", "Hardware");
        p.put("descricao", "O notebook não liga.");
        p.put("observacao", "");
        p.put("tecnico", "");
        p.put("area", "Sup. Técnico");
        p.put("urgencia", "Alta");
        p.put("ocorrencia", "Defeito");
        p.put("naoComputavel", false);
        return p;
    }

    private ResultActions registrar(Map<String, Object> pedido, String usuario, String cargo) throws Exception {
        var r = post("/api/chamados").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(pedido));
        if (usuario != null) r.header(InventarioController.CABECALHO_USUARIO, usuario);
        if (cargo != null) r.header(Cargos.CABECALHO, cargo);
        return mvc.perform(r);
    }

    @Test
    void opcoesTrazemOProximoNumeroEAsListas() throws Exception {
        mvc.perform(get("/api/chamados/opcoes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proximoNumero", is("177458")))
                .andExpect(jsonPath("$.opcoes.setores", hasItem("Protocolo - SEAD")))
                .andExpect(jsonPath("$.opcoes.urgencias", hasItems("Baixa", "Normal", "Alta", "Urgente")));
    }

    @Test
    void triagemRegistraEOChamadoNasceAbertoComOProximoNumero() throws Exception {
        registrar(pedidoValido(), "Lúcia", "Triagem")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.numero", is("177458")))
                .andExpect(jsonPath("$.nSemin", is("NB02")))
                .andExpect(jsonPath("$.contato", is("Carla Mendes")))
                .andExpect(jsonPath("$.status", is("Aberto")))
                .andExpect(jsonPath("$.tecnico", nullValue()))
                .andExpect(jsonPath("$.observacao", nullValue()))
                .andExpect(jsonPath("$.abertoEm", is("2026-11-26T10:00:00")))
                .andExpect(jsonPath("$.registradoPor", is("Lúcia (triagem)")));
        // Entra na lista, e o número seguinte já é outro.
        mvc.perform(get("/api/chamados/177458")).andExpect(jsonPath("$.problema", is("Hardware")));
        mvc.perform(get("/api/chamados?status=Aberto")).andExpect(jsonPath("$[0].numero", is("177458")));
        mvc.perform(get("/api/chamados/opcoes")).andExpect(jsonPath("$.proximoNumero", is("177459")));
    }

    @Test
    void chefeRegistraSemMaquinaEEscolhendoOTecnico() throws Exception {
        Map<String, Object> p = pedidoValido();
        p.put("semMaquina", true);
        p.put("nSemin", "QUALQUER");
        p.put("tecnico", "Magno");
        p.put("area", "");
        registrar(p, "Rafael", "Chefe de TI")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nSemin", nullValue()))
                .andExpect(jsonPath("$.tecnico", is("Magno")))
                .andExpect(jsonPath("$.area", is("Sup. Técnico")));
    }

    @Test
    void tecnicoNaoRegistraETriagemNaoEscolheTecnico() throws Exception {
        registrar(pedidoValido(), "Magno", "Técnico")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", containsString("não registra chamados")));
        Map<String, Object> p = pedidoValido();
        p.put("tecnico", "Diego");
        registrar(p, "Lúcia", "Triagem")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", hasItem(containsString("A Triagem não escolhe o técnico"))));
        registrar(pedidoValido(), null, null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("Informe quem está registrando (nome e cargo).")));
    }

    @Test
    void camposObrigatoriosEListas() throws Exception {
        Map<String, Object> p = new HashMap<>();
        p.put("semMaquina", false);
        p.put("email", "carla");
        p.put("urgencia", "Para ontem");
        registrar(p, "Lúcia", "Triagem")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", hasSize(7)))
                .andExpect(jsonPath("$.erros", hasItems(
                        "Informe o Nº Semin da máquina ou marque “Sem máquina”.",
                        "Escolha ou digite o setor - secretaria.",
                        "Informe o contato que pediu.",
                        "Escolha o problema.",
                        "Escreva a descrição do pedido.",
                        "O e-mail parece incompleto.",
                        "A urgência Para ontem não está na lista.")));
    }

    @Test
    void setorDigitadoAMao() throws Exception {
        Map<String, Object> p = pedidoValido();
        p.put("setor", "  Almoxarifado   Central - SEAD ");
        registrar(p, "Lúcia", "Triagem")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.setor", is("Almoxarifado Central - SEAD")));
        // Igual a um da lista com outras maiúsculas: fica a grafia da lista.
        p.put("setor", "protocolo - sead");
        registrar(p, "Lúcia", "Triagem")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.setor", is("Protocolo - SEAD")));
        p.put("setor", "x".repeat(201));
        registrar(p, "Lúcia", "Triagem")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", hasItem(containsString("O setor passa do limite"))));
    }

    @Test
    void maquinaPrecisaExistirENaoEstarBaixada() throws Exception {
        Map<String, Object> p = pedidoValido();
        p.put("nSemin", "ZZ99");
        registrar(p, "Lúcia", "Triagem")
                .andExpect(jsonPath("$.erros", hasItem(containsString("A máquina ZZ99 não está no inventário"))));

        // Dá baixa na NB02 (modo edição) e tenta abrir chamado para ela.
        String chave = json.readTree(mvc.perform(post("/api/edicao/entrar").contentType(MediaType.APPLICATION_JSON)
                .content("{\"senha\":\"senha-do-teste-unitario\"}")).andReturn().getResponse().getContentAsString()).get("chave").asText();
        mvc.perform(post("/api/inventario/NB02/baixa").header(EdicaoController.CABECALHO, chave).header(InventarioController.CABECALHO_USUARIO, "Magno")
                .contentType(MediaType.APPLICATION_JSON).content("{\"motivo\":\"Descarte\"}")).andExpect(status().isOk());
        registrar(pedidoValido(), "Lúcia", "Triagem")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", hasItem("A máquina NB02 foi baixada (descarte). Use outra máquina ou marque “Sem máquina”.")));
    }
}

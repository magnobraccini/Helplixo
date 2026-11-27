package helplixo.web.inventario;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import helplixo.web.edicao.EdicaoController;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** POST /api/inventario/{nSemin}/softwares: software comercial ou sistema PMSL, só no modo edição. */
@SpringBootTest(properties = "helplixo.edicao.senha=senha-do-teste-unitario")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class SoftwareTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    String chave;

    @BeforeEach
    void entrarNaEdicao() throws Exception {
        String corpo = mvc.perform(post("/api/edicao/entrar").contentType(MediaType.APPLICATION_JSON).content("{\"senha\":\"senha-do-teste-unitario\"}"))
                .andReturn().getResponse().getContentAsString();
        chave = json.readTree(corpo).get("chave").asText();
    }

    private ResultActions adicionar(String nSemin, Map<String, String> pedido, boolean comChave) throws Exception {
        var r = post("/api/inventario/" + nSemin + "/softwares").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(pedido))
                .header(InventarioController.CABECALHO_USUARIO, "Magno");
        if (comChave) r.header(EdicaoController.CABECALHO, chave);
        return mvc.perform(r);
    }

    @Test
    void adicionaComercialEPmslEFicaNoHistorico() throws Exception {
        adicionar("IC21", Map.of("categoria", "comercial", "nome", " 7-Zip ", "licenca", "", "tipo", "Gratuito"), true)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.softwares[-1].nome", is("7-Zip")))
                .andExpect(jsonPath("$.softwares[-1].licenca", is("—")))
                .andExpect(jsonPath("$.softwares[-1].tipo", is("Gratuito")));
        adicionar("IC21", Map.of("categoria", "pmsl", "nome", "Ponto Eletrônico", "linguagem", "Java"), true)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sistemasPmsl[-1].nome", is("Ponto Eletrônico")))
                .andExpect(jsonPath("$.sistemasPmsl[-1].linguagem", is("Java")));
        mvc.perform(get("/api/inventario/IC21"))
                .andExpect(jsonPath("$.historico[*].texto", hasItems("Software adicionado: 7-Zip.", "Sistema PMSL adicionado: Ponto Eletrônico.")))
                .andExpect(jsonPath("$.historico[*].quem", hasItem("Magno")));
    }

    @Test
    void semModoEdicaoDa403() throws Exception {
        adicionar("IC21", Map.of("categoria", "comercial", "nome", "7-Zip"), false).andExpect(status().isForbidden());
    }

    @Test
    void nomeObrigatorioNaoRepeteETipoDaLista() throws Exception {
        adicionar("IC21", Map.of("categoria", "comercial", "nome", " ", "tipo", "Pirata"), true)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros", hasItems("Informe o nome do software.", "Escolha o tipo: OEM, Volume, Assinatura, Gratuito.")));
        adicionar("IC21", Map.of("categoria", "comercial", "nome", "7-zip"), true).andExpect(status().isCreated());
        adicionar("IC21", Map.of("categoria", "comercial", "nome", "7-ZIP"), true)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.erros[0]", is("7-ZIP já está cadastrado nesta máquina.")));
        adicionar("ZZ99", Map.of("categoria", "comercial", "nome", "x"), true).andExpect(status().isNotFound());
    }
}

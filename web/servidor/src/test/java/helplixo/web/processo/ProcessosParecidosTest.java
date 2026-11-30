package helplixo.web.processo;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/** GET /api/processos/parecidos?texto=: palavras em comum (mínimo 2), sem acento, pela raiz de 5 letras. */
@SpringBootTest
@AutoConfigureMockMvc
class ProcessosParecidosTest {

    @Autowired
    MockMvc mvc;

    @Test
    void oChamadoDoSigemAchaOProcessoDoSigemComAsPalavrasEmComum() throws Exception {
        String texto = "Sistema da Folha Solicito a configuração do programa SIGEM para abrir arquivos PDF e XLS. Computador: CC1261 e CC288.";
        mvc.perform(get("/api/processos/parecidos").param("texto", texto))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].titulo", is("Configurar SIGEM para abrir PDF e XLS")))
                // "configuração" e "Configurar" casam pela raiz; "Sistema" e "Folha" casam com a pasta "Sistemas › Sistema da Folha"; "programa", "arquivos" e "para" não contam.
                .andExpect(jsonPath("$[0].palavras", containsInAnyOrder("configuração", "sigem", "abrir", "pdf", "xls", "sistema", "folha")));
    }

    @Test
    void umaPalavraSoNaoBasta() throws Exception {
        // "impressora" aparece no título e na pasta, mas é a mesma palavra: só 1 em comum.
        mvc.perform(get("/api/processos/parecidos").param("texto", "A impressora parou de puxar o papel"))
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/processos/parecidos").param("texto", "Impressora de rede não aparece"))
                .andExpect(jsonPath("$[0].titulo", is("Configurar impressora de rede")))
                .andExpect(jsonPath("$[0].palavras", contains("impressora", "rede")));
    }

    @Test
    void noMaximo3() throws Exception {
        mvc.perform(get("/api/processos/parecidos").param("texto", "configurar resetar desbloquear limpar mapear senha usuario unidade fila impressao rede sigem pdf"))
                .andExpect(jsonPath("$", hasSize(3)));
    }
}

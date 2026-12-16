package helplixo.web.processo;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import helplixo.web.processo.Processo.Bloco;
import helplixo.web.processo.Processo.TipoBloco;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** O texto do editor rico do Helplixo desktop 0.5.0 ("stepsHtml") vira blocos sem perder nada. Exemplos inventados. */
class HtmlEmBlocosTest {

    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-0000000000aa");

    @TempDir
    Path pasta;

    @Test
    void negritoNoInicioSeguidoDeQuebraViraTituloEParagrafo() {
        List<Bloco> b = HtmlEmBlocos.converter(ID, "<p><b>Configuração</b><br>Acessar a máquina &quot;\\\\PC01&quot; e conectar.</p>");
        assertThat(b).extracting(Bloco::tipo).containsExactly(TipoBloco.HEADING, TipoBloco.PARAGRAPH);
        assertThat(b).extracting(Bloco::texto).containsExactly("Configuração", "Acessar a máquina \"\\\\PC01\" e conectar.");
    }

    @Test
    void fonteEmVoltaDoTituloNaoAtrapalha() {
        List<Bloco> b = HtmlEmBlocos.converter(ID,
                "<p><b><font size=\"5\">Procedimento</font></b></p><p><b><font size=\"4\">Reiniciando</font></b><font size=\"5\"><br></font>Abra os Serviços</p>");
        assertThat(b).extracting(Bloco::tipo).containsExactly(TipoBloco.HEADING, TipoBloco.HEADING, TipoBloco.PARAGRAPH);
        assertThat(b).extracting(Bloco::texto).containsExactly("Procedimento", "Reiniciando", "Abra os Serviços");
    }

    @Test
    void negritoNoMeioFicaParagrafoComOTextoInteiro() {
        List<Bloco> b = HtmlEmBlocos.converter(ID, "<p align=\"left\">Pressione <b>Shift + F10</b> e digite o comando.</p><p></p><p>&nbsp;</p>");
        assertThat(b).singleElement().satisfies(x -> {
            assertThat(x.tipo()).isEqualTo(TipoBloco.PARAGRAPH);
            assertThat(x.texto()).isEqualTo("Pressione Shift + F10 e digite o comando.");
        });
    }

    @Test
    void fraseLongaEmNegritoFicaParagrafoEmNegrito() {
        String frase = "Depois disso o programa da máquina já fica configurado e aplicado para todos os usuários";
        assertThat(HtmlEmBlocos.converter(ID, "<p><b>" + frase + "</b></p>")).singleElement().satisfies(x -> {
            assertThat(x.tipo()).isEqualTo(TipoBloco.PARAGRAPH);
            assertThat(x.negrito()).isTrue();
        });
    }

    @Test
    void marcasNuncaChegamNaTelaEIdsSeRepetem() {
        String html = "<p>Use <script>alert(1)</script>o &lt;b&gt; e &#65;</p>";
        List<Bloco> a = HtmlEmBlocos.converter(ID, html);
        assertThat(a).singleElement().extracting(Bloco::texto).isEqualTo("Use alert(1)o <b> e A");
        assertThat(HtmlEmBlocos.converter(ID, html)).extracting(Bloco::id).isEqualTo(a.stream().map(Bloco::id).toList());
    }

    @Test
    void semTextoNaoHaBlocos() {
        assertThat(HtmlEmBlocos.converter(ID, null)).isEmpty();
        assertThat(HtmlEmBlocos.converter(ID, "  ")).isEmpty();
    }

    @Test
    void oRepositorioLeOTextoRicoQuandoNaoHaBlocos() throws Exception {
        Files.createDirectories(pasta.resolve("processes"));
        Files.writeString(pasta.resolve("processes/" + ID + ".json"), """
                { "id" : "%s", "folderId" : null, "title" : "Instalar programa", "tags" : [ ], "steps" : [ ],
                  "stepsHtml" : "<p><b>Instalação</b><br>Execute como administrador.</p>",
                  "content" : [ ], "links" : [ ], "archived" : false, "deleted" : false }
                """.formatted(ID), StandardCharsets.UTF_8);
        ProcessoRepositorio repo = new ProcessoRepositorioMemoria(new ObjectMapper().findAndRegisterModules(), pasta.toUri().toString());
        assertThat(repo.processos()).singleElement().satisfies(p ->
                assertThat(p.conteudo()).extracting(Bloco::texto).containsExactly("Instalação", "Execute como administrador."));
    }
}

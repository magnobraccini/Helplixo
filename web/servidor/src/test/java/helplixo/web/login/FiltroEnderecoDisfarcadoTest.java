package helplixo.web.login;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/** O porteiro não pode ser enganado por um endereço escrito de outro jeito (%61 = "a"). Usa o servidor de verdade (Tomcat). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "helplixo.login.obrigatorio=true")
class FiltroEnderecoDisfarcadoTest {

    @LocalServerPort
    int porta;

    @ParameterizedTest
    @ValueSource(strings = {"/api/chamados", "/%61pi/chamados", "/api;x=1/chamados", "//api/chamados", "/x/../api/chamados", "/api%2Fchamados"})
    void semSessaoNuncaEntregaDados(String endereco) throws Exception {
        HttpResponse<String> r = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + porta + endereco)).header("X-Cargo", "Chefe de TI").build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).as(endereco).isGreaterThanOrEqualTo(400);
        assertThat(r.body()).doesNotContain("177456");
    }
}

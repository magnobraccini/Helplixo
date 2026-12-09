package helplixo.web.arquivo;

import helplixo.web.Cargos;
import helplixo.web.edicao.EdicaoController;
import helplixo.web.edicao.EdicaoServico;
import helplixo.web.inventario.InventarioController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Anexos dos chamados e das máquinas. O arquivo vai no campo "arquivo" (multipart).
 * Chamados:  GET/POST /api/chamados/{numero}/arquivos, GET/DELETE /api/chamados/{numero}/arquivos/{id}
 * Máquinas:  GET/POST /api/inventario/{nSemin}/arquivos, GET/DELETE /api/inventario/{nSemin}/arquivos/{id} (enviar e apagar: modo edição)
 * Quem faz: X-Usuario e X-Cargo (com o login, vêm da sessão).
 */
@RestController
public class ArquivoController {

    private final ArquivoServico servico;
    private final EdicaoServico edicao;

    public ArquivoController(ArquivoServico servico, EdicaoServico edicao) {
        this.servico = servico;
        this.edicao = edicao;
    }

    // ---------- chamados ----------

    @GetMapping("/api/chamados/{numero}/arquivos")
    public List<Arquivo> doChamado(@PathVariable String numero) {
        return servico.doChamado(numero);
    }

    @PostMapping(value = "/api/chamados/{numero}/arquivos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public Arquivo anexarAoChamado(@PathVariable String numero, @RequestPart("arquivo") MultipartFile arquivo,
                                   @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                                   @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) throws IOException {
        return servico.anexarAoChamado(numero, arquivo.getOriginalFilename(), arquivo.getContentType(), arquivo.getBytes(), usuario, cargo);
    }

    @GetMapping("/api/chamados/{numero}/arquivos/{id}")
    public ResponseEntity<byte[]> baixarDoChamado(@PathVariable String numero, @PathVariable UUID id) {
        return baixar(servico.doChamado(numero, id));
    }

    @DeleteMapping("/api/chamados/{numero}/arquivos/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void apagarDoChamado(@PathVariable String numero, @PathVariable UUID id,
                                @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                                @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        servico.apagarDoChamado(numero, id, usuario, cargo);
    }

    // ---------- máquinas ----------

    @GetMapping("/api/inventario/{nSemin}/arquivos")
    public List<Arquivo> daMaquina(@PathVariable String nSemin) {
        return servico.daMaquina(nSemin);
    }

    @PostMapping(value = "/api/inventario/{nSemin}/arquivos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public Arquivo anexarAMaquina(@PathVariable String nSemin, @RequestPart("arquivo") MultipartFile arquivo,
                                  @RequestHeader(value = EdicaoController.CABECALHO, required = false) String chave,
                                  @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario) throws IOException {
        edicao.exigir(chave);
        return servico.anexarAMaquina(nSemin, arquivo.getOriginalFilename(), arquivo.getContentType(), arquivo.getBytes(), usuario);
    }

    @GetMapping("/api/inventario/{nSemin}/arquivos/{id}")
    public ResponseEntity<byte[]> baixarDaMaquina(@PathVariable String nSemin, @PathVariable UUID id) {
        return baixar(servico.daMaquina(nSemin, id));
    }

    @DeleteMapping("/api/inventario/{nSemin}/arquivos/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void apagarDaMaquina(@PathVariable String nSemin, @PathVariable UUID id,
                                @RequestHeader(value = EdicaoController.CABECALHO, required = false) String chave,
                                @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                                @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        edicao.exigir(chave);
        servico.apagarDaMaquina(nSemin, id, usuario, cargo);
    }

    /** Imagens abrem no navegador; o resto vem como download. */
    private ResponseEntity<byte[]> baixar(Arquivo a) {
        ContentDisposition modo = (a.categoria().equals("imagem") ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(a.nome(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().header("Content-Disposition", modo.toString())
                .contentType(MediaTypeFactory.getMediaType(a.nome()).orElse(MediaType.APPLICATION_OCTET_STREAM))
                .body(servico.conteudo(a));
    }
}

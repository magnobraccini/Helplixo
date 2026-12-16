package helplixo.web.processo;

import helplixo.web.RegraVioladaException;
import helplixo.web.edicao.EdicaoController;
import helplixo.web.edicao.EdicaoServico;
import helplixo.web.inventario.InventarioController;
import helplixo.web.login.FiltroDeSessao;
import helplixo.web.login.SessaoServico;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.multipart.MultipartFile;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * API de processos (só leitura):
 * GET /api/processos/arvore      a árvore de pastas com os processos
 * GET /api/processos/{id}        um processo inteiro, com o caminho de pastas
 * GET /api/processos?q=sigem     busca por título, descrição, tags e conteúdo (ignora acentos)
 */
@RestController
@RequestMapping("/api/processos")
public class ProcessoController {

    private final ProcessoRepositorio repositorio;

    private final ProcessoEdicaoServico edicaoDeProcessos;
    private final EdicaoServico edicao;

    private final HistoricoRepositorio historico;
    private final java.time.Clock relogio;

    public ProcessoController(ProcessoRepositorio repositorio, ProcessoEdicaoServico edicaoDeProcessos, EdicaoServico edicao,
                              HistoricoRepositorio historico, java.time.Clock relogio) {
        this.relogio = relogio;
        this.repositorio = repositorio;
        this.historico = historico;
        this.edicaoDeProcessos = edicaoDeProcessos;
        this.edicao = edicao;
    }

    // ---------- criar e editar (exigem o modo edição; ficam na memória) ----------

    @PostMapping("/pastas")
    @ResponseStatus(HttpStatus.CREATED)
    public Pasta criarPasta(@RequestBody ProcessoEdicaoServico.PedidoPasta pedido,
                            @RequestHeader(value = EdicaoController.CABECALHO, required = false) String chave) {
        edicao.exigir(chave);
        return edicaoDeProcessos.criarPasta(pedido);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DetalheProcesso criar(@RequestBody ProcessoEdicaoServico.PedidoProcesso pedido,
                                 @RequestHeader(value = EdicaoController.CABECALHO, required = false) String chave) {
        edicao.exigir(chave);
        Processo novo = edicaoDeProcessos.criar(pedido);
        return new DetalheProcesso(novo, caminho(novo.pasta()));
    }

    @PutMapping("/{id}")
    public DetalheProcesso editar(@PathVariable UUID id, @RequestBody ProcessoEdicaoServico.PedidoProcesso pedido,
                                  @RequestHeader(value = EdicaoController.CABECALHO, required = false) String chave) {
        edicao.exigir(chave);
        Processo editado = edicaoDeProcessos.editar(existente(id), pedido);
        return new DetalheProcesso(editado, caminho(editado.pasta()));
    }

    // ---------- histórico de cada pessoa ----------

    /** Quantos processos a lista "Abertos por você" mostra. */
    static final int RECENTES = 8;

    public record Recente(UUID id, String titulo, String caminho, LocalDateTime em) {}

    /** A tela avisa que a pessoa abriu o processo. Sem login (só nos testes antigos), não há de quem guardar. */
    @PostMapping("/{id}/aberto")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void aberto(@PathVariable UUID id, @RequestAttribute(name = FiltroDeSessao.ATRIBUTO, required = false) SessaoServico.Usuario quem) {
        Processo p = existente(id);
        if (quem != null) historico.registrar(quem.login(), p.id(), LocalDateTime.now(relogio));
    }

    /** Os últimos processos que a pessoa que está usando abriu (os apagados ou arquivados depois somem da lista). */
    @GetMapping("/recentes")
    public List<Recente> recentes(@RequestAttribute(name = FiltroDeSessao.ATRIBUTO, required = false) SessaoServico.Usuario quem) {
        if (quem == null) return List.of();
        return historico.recentes(quem.login(), HistoricoRepositorio.GUARDADOS).stream()
                .flatMap(a -> repositorio.porId(a.processo()).stream()
                        .map(p -> new Recente(p.id(), p.titulo(), String.join(" › ", caminho(p.pasta())), a.em())))
                .limit(RECENTES)
                .toList();
    }

    // ---------- anexos e imagens ----------

    @GetMapping("/{id}/anexos")
    public List<ProcessoEdicaoServico.Anexo> anexos(@PathVariable UUID id) {
        return edicaoDeProcessos.anexosDe(existente(id).id());
    }

    /** Envia um arquivo (campo "arquivo"). Limites da tabela das regras de negócio. */
    @PostMapping(value = "/{id}/anexos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ProcessoEdicaoServico.Anexo anexar(@PathVariable UUID id, @RequestPart("arquivo") MultipartFile arquivo,
                                               @RequestHeader(value = EdicaoController.CABECALHO, required = false) String chave,
                                               @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario)
            throws IOException {
        edicao.exigir(chave);
        String quem = usuario == null || usuario.isBlank() ? "não identificado" : usuario.trim();
        return edicaoDeProcessos.anexar(existente(id).id(), arquivo.getOriginalFilename(), arquivo.getContentType(), arquivo.getBytes(), quem);
    }

    /** Baixa um anexo. Imagens abrem no navegador; o resto vem como download. */
    @GetMapping("/{id}/anexos/{anexo}")
    public ResponseEntity<byte[]> baixarAnexo(@PathVariable UUID id, @PathVariable UUID anexo) {
        ProcessoEdicaoServico.Anexo a = edicaoDeProcessos.anexo(id, anexo)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Anexo não encontrado."));
        ContentDisposition modo = (a.categoria().equals("imagem") ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(a.nome(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().header("Content-Disposition", modo.toString())
                .contentType(MediaTypeFactory.getMediaType(a.nome()).orElse(MediaType.APPLICATION_OCTET_STREAM))
                .body(edicaoDeProcessos.conteudo(a.id()));
    }

    /** As imagens dos processos do Helplixo atual (url "anexos/tela.png", relativa à pasta de dados). */
    @GetMapping("/imagem")
    public ResponseEntity<byte[]> imagem(@RequestParam String caminho) throws IOException {
        String ext = caminho.contains(".") ? caminho.substring(caminho.lastIndexOf('.') + 1).toLowerCase() : "";
        if (!ProcessoEdicaoServico.IMAGENS.contains(ext)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Imagem não encontrada.");
        Resource r = repositorio.arquivo(caminho).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Imagem não encontrada."));
        try (var entrada = r.getInputStream()) {
            return ResponseEntity.ok().contentType(MediaTypeFactory.getMediaType(caminho).orElse(MediaType.APPLICATION_OCTET_STREAM))
                    .body(entrada.readAllBytes());
        }
    }

    private Processo existente(UUID id) {
        return repositorio.porId(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Processo não encontrado."));
    }

    public record ItemProcesso(UUID id, String titulo, LocalDateTime atualizadoEm) {}

    /** Uma pasta da árvore. total = quantos processos há nela e nas subpastas. */
    public record NoPasta(UUID id, String nome, List<NoPasta> pastas, List<ItemProcesso> processos, int total) {}

    /** semPasta = processos cuja pasta não existe mais (para nada sumir sem aviso). */
    public record Arvore(List<NoPasta> pastas, List<ItemProcesso> semPasta) {}

    public record DetalheProcesso(Processo processo, List<String> caminho) {}

    public record ItemBusca(UUID id, String titulo, String caminho) {}

    @GetMapping("/arvore")
    public Arvore arvore() {
        List<Pasta> pastas = repositorio.pastas();
        List<Processo> processos = repositorio.processos();
        List<UUID> idsPastas = pastas.stream().map(Pasta::id).toList();
        List<ItemProcesso> semPasta = processos.stream()
                .filter(p -> p.pasta() == null || !idsPastas.contains(p.pasta()))
                .map(ProcessoController::item).sorted(Comparator.comparing(ItemProcesso::titulo)).toList();
        return new Arvore(filhas(null, pastas, processos), semPasta);
    }

    private static List<NoPasta> filhas(UUID pai, List<Pasta> pastas, List<Processo> processos) {
        return pastas.stream()
                .filter(p -> Objects.equals(p.pastaPai(), pai))
                .sorted(Comparator.comparingInt(Pasta::ordem).thenComparing(Pasta::nome))
                .map(p -> {
                    List<NoPasta> sub = filhas(p.id(), pastas, processos);
                    List<ItemProcesso> aqui = processos.stream().filter(x -> p.id().equals(x.pasta()))
                            .map(ProcessoController::item).sorted(Comparator.comparing(ItemProcesso::titulo)).toList();
                    int total = aqui.size() + sub.stream().mapToInt(NoPasta::total).sum();
                    return new NoPasta(p.id(), p.nome(), sub, aqui, total);
                })
                .toList();
    }

    private static ItemProcesso item(Processo p) {
        return new ItemProcesso(p.id(), p.titulo(), p.atualizadoEm());
    }

    @GetMapping("/{id}")
    public DetalheProcesso detalhe(@PathVariable UUID id) {
        Processo p = repositorio.porId(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Processo " + id + " não encontrado."));
        return new DetalheProcesso(p, caminho(p.pasta()));
    }

    /** Nomes das pastas, da raiz até a pasta do processo. */
    private List<String> caminho(UUID pasta) {
        List<String> nomes = new ArrayList<>();
        UUID atual = pasta;
        for (int guarda = 0; atual != null && guarda < 50; guarda++) { // guarda: evita laço se o arquivo tiver um ciclo
            Pasta p = repositorio.pasta(atual).orElse(null);
            if (p == null) break;
            nomes.add(p.nome());
            atual = p.pastaPai();
        }
        Collections.reverse(nomes);
        return nomes;
    }

    @GetMapping
    public List<ItemBusca> buscar(@RequestParam String q) {
        String termo = semAcento(q.trim());
        if (termo.length() < 2) {
            throw new RegraVioladaException(List.of("Digite pelo menos 2 letras para procurar."));
        }
        return repositorio.processos().stream()
                .filter(p -> semAcento(p.textoParaBusca()).contains(termo))
                .sorted(Comparator.comparing(Processo::titulo))
                .map(p -> new ItemBusca(p.id(), p.titulo(), String.join(" › ", caminho(p.pasta()))))
                .toList();
    }

    /** Um processo parecido com o chamado: as palavras em comum explicam o porquê. */
    public record Parecido(UUID id, String titulo, String caminho, List<String> palavras) {}

    /** Palavras que aparecem em quase todo pedido e não ajudam a achar o processo (como na maquete). */
    private static final Set<String> COMUNS = Set.of("para", "com", "que", "nao", "uma", "desde", "fica", "esta", "meu", "minha", "hoje",
            "preciso", "solicito", "computador", "programa", "arquivos");
    static final int MINIMO_EM_COMUM = 2;
    static final int MAXIMO_PARECIDOS = 3;

    /**
     * Processos parecidos com um chamado (regras de negócio: palavras em comum, mínimo 2).
     * GET /api/processos/parecidos?texto=problema e descrição do chamado
     * Compara sem acento, ignora palavras curtas e comuns, e considera iguais as que começam com as mesmas 5 letras
     * ("impressora" e "impressão"). Olha o título do processo e o nome das pastas. Devolve os 3 com mais palavras em comum.
     */
    @GetMapping("/parecidos")
    public List<Parecido> parecidos(@RequestParam String texto) {
        Map<String, String> doChamado = new LinkedHashMap<>();
        // guarda a palavra como foi escrita no chamado (com acento), para a tela mostrar "configuração"
        Arrays.stream((texto == null ? "" : texto).toLowerCase().split("[^\\p{L}0-9]+"))
                .filter(original -> palavras(original).size() == 1)
                .forEach(original -> doChamado.putIfAbsent(raiz(semAcento(original)), original));
        record Pontuado(Parecido parecido, int pontos) {}
        return repositorio.processos().stream()
                .map(proc -> {
                    String caminho = String.join(" › ", caminho(proc.pasta()));
                    List<String> comuns = palavras(proc.titulo() + " " + caminho).stream()
                            .map(w -> doChamado.get(raiz(w))).filter(Objects::nonNull).distinct().toList();
                    return new Pontuado(new Parecido(proc.id(), proc.titulo(), caminho, comuns), comuns.size());
                })
                .filter(x -> x.pontos() >= MINIMO_EM_COMUM)
                .sorted(Comparator.comparingInt(Pontuado::pontos).reversed().thenComparing(x -> x.parecido().titulo()))
                .limit(MAXIMO_PARECIDOS)
                .map(Pontuado::parecido)
                .toList();
    }

    private static List<String> palavras(String texto) {
        return Arrays.stream(semAcento(texto == null ? "" : texto).split("[^a-z0-9]+"))
                .filter(w -> w.length() >= 3 && !COMUNS.contains(w))
                .toList();
    }

    private static String raiz(String palavra) {
        return palavra.length() > 5 ? palavra.substring(0, 5) : palavra;
    }

    static String semAcento(String s) {
        return Normalizer.normalize(s.toLowerCase(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }
}

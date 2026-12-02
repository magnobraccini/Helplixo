package helplixo.web.processo;

import helplixo.web.RegraVioladaException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Criar pastas, criar e editar processos e anexar arquivos (regras de negócio, "Processos"). Tudo exige o modo edição
 * (conferido no controller). Grava pelos repositórios (memória ou banco): os arquivos do Helplixo atual nunca são alterados.
 */
@Service
public class ProcessoEdicaoServico {

    // ---------- limites dos anexos (regras de negócio, tabela "Anexo | Limite") ----------
    static final long MB = 1024 * 1024;
    static final Set<String> IMAGENS = Set.of("png", "jpg", "jpeg", "gif", "webp");
    static final Set<String> DOCUMENTOS = Set.of("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "txt", "csv");
    static final Set<String> PACOTES = Set.of("zip", "7z", "rar");
    static final Set<String> PROGRAMAS = Set.of("exe", "msi", "bat", "cmd", "ps1", "vbs", "js");
    static final long LIMITE_IMAGEM = 10 * MB, LIMITE_DOCUMENTO = 25 * MB, LIMITE_PACOTE = 100 * MB, LIMITE_TOTAL = 200 * MB;

    /** A ficha do anexo (o que o banco vai guardar). O conteúdo fica à parte. */
    public record Anexo(UUID id, UUID processo, String nome, String categoria, String tipoConteudo, long tamanho, String hash,
                        String quem, LocalDateTime em) {}

    /** O que a tela manda ao criar ou editar um processo. pasta vazia = sem pasta. */
    public record PedidoProcesso(String titulo, UUID pasta, String descricao, String responsavel, List<String> tags,
                                 List<Processo.Bloco> conteudo) {}

    public record PedidoPasta(String nome, UUID pastaPai) {}

    private final ProcessoRepositorio repositorio;
    private final Clock relogio;
    private final AnexoRepositorio anexos;
    private final long maximoArquivo, maximoProcesso;

    /** maximo-mb e maximo-processo-mb só diminuem os limites acima (demonstração na nuvem, com pouco espaço). 0 = valem os normais. */
    public ProcessoEdicaoServico(ProcessoRepositorio repositorio, AnexoRepositorio anexos, Clock relogio,
                                 @Value("${helplixo.anexos.maximo-mb:0}") long maximoMb,
                                 @Value("${helplixo.anexos.maximo-processo-mb:0}") long maximoProcessoMb) {
        this.maximoArquivo = maximoMb > 0 ? maximoMb * MB : Long.MAX_VALUE;
        this.maximoProcesso = maximoProcessoMb > 0 ? Math.min(maximoProcessoMb * MB, LIMITE_TOTAL) : LIMITE_TOTAL;
        this.repositorio = repositorio;
        this.anexos = anexos;
        this.relogio = relogio;
    }

    // ---------- pastas ----------

    public Pasta criarPasta(PedidoPasta p) {
        String nome = p.nome() == null ? "" : p.nome().trim();
        List<String> erros = new ArrayList<>();
        if (nome.isEmpty()) erros.add("Dê um nome à pasta.");
        if (p.pastaPai() != null && repositorio.pasta(p.pastaPai()).isEmpty()) erros.add("A pasta de cima não existe.");
        boolean repetida = repositorio.pastas().stream()
                .anyMatch(x -> Objects.equals(x.pastaPai(), p.pastaPai()) && x.nome().equalsIgnoreCase(nome));
        if (!nome.isEmpty() && repetida) erros.add("Já existe uma pasta " + nome + " neste lugar.");
        if (!erros.isEmpty()) throw new RegraVioladaException(erros);
        int ordem = (int) repositorio.pastas().stream().filter(x -> Objects.equals(x.pastaPai(), p.pastaPai())).count();
        Pasta nova = new Pasta(UUID.randomUUID(), p.pastaPai(), nome, null, true, false, ordem);
        repositorio.adicionar(nova);
        return nova;
    }

    // ---------- processos ----------

    public Processo criar(PedidoProcesso p) {
        List<Processo.Bloco> blocos = conferir(p, null);
        LocalDateTime agora = LocalDateTime.now(relogio);
        Processo novo = new Processo(UUID.randomUUID(), p.pasta(), p.titulo().trim(), vazioNulo(p.descricao()), null, null,
                vazioNulo(p.responsavel()), null, limparTags(p.tags()), List.of(), blocos, null, List.of(), agora, agora, false, false);
        repositorio.salvar(novo);
        return novo;
    }

    public Processo editar(Processo atual, PedidoProcesso p) {
        List<Processo.Bloco> blocos = conferir(p, atual.id());
        // os passos do formato antigo continuam como estavam (o editor da web trabalha com blocos)
        Processo editado = new Processo(atual.id(), p.pasta(), p.titulo().trim(), vazioNulo(p.descricao()), atual.objetivo(),
                atual.preRequisitos(), vazioNulo(p.responsavel()), atual.categoria(), limparTags(p.tags()), atual.passos(), blocos,
                atual.observacoes(), atual.links(), atual.criadoEm(), LocalDateTime.now(relogio), false, false);
        repositorio.salvar(editado);
        return editado;
    }

    /** Confere o pedido e devolve os blocos limpos (com id). proprio = o processo que está sendo editado. */
    private List<Processo.Bloco> conferir(PedidoProcesso p, UUID proprio) {
        List<String> erros = new ArrayList<>();
        String titulo = p.titulo() == null ? "" : p.titulo().trim();
        if (titulo.isEmpty()) erros.add("Dê um título ao processo.");
        if (p.pasta() != null && repositorio.pasta(p.pasta()).isEmpty()) erros.add("A pasta escolhida não existe.");
        boolean repetido = repositorio.processos().stream()
                .anyMatch(x -> !x.id().equals(proprio) && Objects.equals(x.pasta(), p.pasta()) && x.titulo().equalsIgnoreCase(titulo));
        if (!titulo.isEmpty() && repetido) erros.add("Já existe um processo \"" + titulo + "\" nesta pasta.");
        List<Processo.Bloco> blocos = new ArrayList<>();
        List<Processo.Bloco> pedidos = p.conteudo() == null ? List.of() : p.conteudo();
        for (int i = 0; i < pedidos.size(); i++) {
            Processo.Bloco b = pedidos.get(i);
            String onde = "Bloco " + (i + 1) + ": ";
            if (b == null || b.tipo() == null) {
                erros.add(onde + "escolha o tipo.");
                continue;
            }
            String texto = b.texto() == null ? "" : b.texto().strip();
            String url = b.url() == null ? "" : b.url().trim();
            boolean precisaUrl = b.tipo() == Processo.TipoBloco.LINK || b.tipo() == Processo.TipoBloco.IMAGE;
            if (precisaUrl && url.isEmpty()) erros.add(onde + (b.tipo() == Processo.TipoBloco.LINK ? "informe o endereço do link." : "escolha a imagem."));
            if (!precisaUrl && texto.isEmpty()) erros.add(onde + "escreva o texto (ou apague o bloco).");
            blocos.add(new Processo.Bloco(b.id() != null ? b.id() : UUID.randomUUID(), b.tipo(), texto.isEmpty() ? null : texto,
                    url.isEmpty() ? null : url, b.negrito(), b.italico(), b.sublinhado()));
        }
        if (!erros.isEmpty()) throw new RegraVioladaException(erros);
        return blocos;
    }

    private static String vazioNulo(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static List<String> limparTags(List<String> tags) {
        return tags == null ? List.of() : tags.stream().filter(t -> t != null && !t.isBlank()).map(String::trim).distinct().toList();
    }

    // ---------- anexos ----------

    public List<Anexo> anexosDe(UUID processo) {
        return anexos.anexosDe(processo);
    }

    public Optional<Anexo> anexo(UUID processo, UUID id) {
        return anexos.anexo(processo, id);
    }

    public byte[] conteudo(UUID anexo) {
        return anexos.conteudo(anexo);
    }

    public synchronized Anexo anexar(UUID processo, String nomeOriginal, String tipoConteudo, byte[] dados, String quem) {
        String nome = nomeOriginal == null ? "" : nomeOriginal.replace('\\', '/');
        nome = nome.substring(nome.lastIndexOf('/') + 1).trim();
        String ext = nome.contains(".") ? nome.substring(nome.lastIndexOf('.') + 1).toLowerCase() : "";
        long tamanho = dados.length;
        List<String> erros = new ArrayList<>();
        String categoria;
        long limite;
        if (IMAGENS.contains(ext)) { categoria = "imagem"; limite = LIMITE_IMAGEM; }
        else if (DOCUMENTOS.contains(ext)) { categoria = "documento"; limite = LIMITE_DOCUMENTO; }
        else if (PACOTES.contains(ext)) { categoria = "pacote"; limite = LIMITE_PACOTE; }
        else { categoria = null; limite = 0; }
        limite = Math.min(limite, maximoArquivo);
        if (nome.isEmpty() || tamanho == 0) erros.add("Escolha um arquivo (ele não pode estar vazio).");
        else if (PROGRAMAS.contains(ext)) erros.add("Programas (." + ext + ") só podem ser anexados dentro de um .zip.");
        else if (categoria == null) erros.add("Tipo de arquivo não aceito (." + ext + "). Aceitos: imagens, documentos e pacotes .zip, .7z, .rar.");
        else if (tamanho > limite) erros.add(nome + " passa do limite de " + (limite / MB) + " MB para " + Map.of("imagem", "imagens", "documento", "documentos", "pacote", "pacotes").get(categoria) + ".");
        long usado = anexosDe(processo).stream().mapToLong(Anexo::tamanho).sum();
        if (erros.isEmpty() && usado + tamanho > maximoProcesso) {
            erros.add("O processo passaria de " + (maximoProcesso / MB) + " MB em anexos (já tem " + (usado / MB) + " MB).");
        }
        if (!erros.isEmpty()) throw new RegraVioladaException(erros);
        Anexo a = new Anexo(UUID.randomUUID(), processo, nome, categoria, tipoConteudo == null ? "application/octet-stream" : tipoConteudo,
                tamanho, sha256(dados), quem, LocalDateTime.now(relogio));
        anexos.guardar(a, dados);
        return a;
    }

    private static String sha256(byte[] dados) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(dados));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

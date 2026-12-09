package helplixo.web.processo;

import helplixo.web.trilha.Evento;
import helplixo.web.trilha.Trilha;
import helplixo.web.RegraVioladaException;
import helplixo.web.arquivo.ConferenciaDeArquivo;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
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

    // ---------- anexos: as regras de cada arquivo ficam em ConferenciaDeArquivo; aqui, só o limite por processo ----------
    static final long MB = ConferenciaDeArquivo.MB, LIMITE_TOTAL = ConferenciaDeArquivo.LIMITE_TOTAL;
    static final Set<String> IMAGENS = ConferenciaDeArquivo.IMAGENS;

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
    private final Trilha trilha;

    /** maximo-mb e maximo-processo-mb só diminuem os limites acima (demonstração na nuvem, com pouco espaço). 0 = valem os normais. */
    public ProcessoEdicaoServico(ProcessoRepositorio repositorio, AnexoRepositorio anexos, Clock relogio,
                                 @Value("${helplixo.anexos.maximo-mb:0}") long maximoMb,
                                 @Value("${helplixo.anexos.maximo-processo-mb:0}") long maximoProcessoMb, Trilha trilha) {
        this.trilha = trilha;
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
        trilha.registrar(Evento.PROCESSO, "criou a pasta", nome, p.pastaPai() == null ? null : "dentro de " + nomeDaPasta(p.pastaPai()));
        return nova;
    }

    // ---------- processos ----------

    public Processo criar(PedidoProcesso p) {
        List<Processo.Bloco> blocos = conferir(p, null);
        LocalDateTime agora = LocalDateTime.now(relogio);
        Processo novo = new Processo(UUID.randomUUID(), p.pasta(), p.titulo().trim(), vazioNulo(p.descricao()), null, null,
                vazioNulo(p.responsavel()), null, limparTags(p.tags()), List.of(), blocos, null, List.of(), agora, agora, false, false);
        repositorio.salvar(novo);
        trilha.registrar(Evento.PROCESSO, "criou o processo", novo.titulo(), "pasta " + nomeDaPasta(novo.pasta()));
        return novo;
    }

    public Processo editar(Processo atual, PedidoProcesso p) {
        List<Processo.Bloco> blocos = conferir(p, atual.id());
        // os passos do formato antigo continuam como estavam (o editor da web trabalha com blocos)
        Processo editado = new Processo(atual.id(), p.pasta(), p.titulo().trim(), vazioNulo(p.descricao()), atual.objetivo(),
                atual.preRequisitos(), vazioNulo(p.responsavel()), atual.categoria(), limparTags(p.tags()), atual.passos(), blocos,
                atual.observacoes(), atual.links(), atual.criadoEm(), LocalDateTime.now(relogio), false, false);
        repositorio.salvar(editado);
        String mudancas = Trilha.juntar(Trilha.mudou("título", atual.titulo(), editado.titulo()),
                Trilha.mudou("pasta", nomeDaPasta(atual.pasta()), nomeDaPasta(editado.pasta())),
                Trilha.mudou("responsável", atual.responsavel(), editado.responsavel()),
                Trilha.mudou("tags", String.join(", ", atual.tags()), String.join(", ", editado.tags())),
                Objects.equals(atual.descricao(), editado.descricao()) ? null : "descrição alterada",
                Objects.equals(atual.conteudo(), editado.conteudo()) ? null : "conteúdo alterado");
        trilha.registrar(Evento.PROCESSO, "editou o processo", editado.titulo(), mudancas == null ? "nada mudou" : mudancas);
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

    private String nomeDaPasta(UUID id) {
        return id == null ? "(raiz)" : repositorio.pasta(id).map(Pasta::nome).orElse("(raiz)");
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
        ConferenciaDeArquivo.Conferido ok = ConferenciaDeArquivo.conferir(nomeOriginal, dados, maximoArquivo);
        long usado = anexosDe(processo).stream().mapToLong(Anexo::tamanho).sum();
        if (usado + dados.length > maximoProcesso) {
            throw new RegraVioladaException(List.of("O processo passaria de " + (maximoProcesso / MB) + " MB em anexos (já tem " + (usado / MB) + " MB)."));
        }
        Anexo a = new Anexo(UUID.randomUUID(), processo, ok.nome(), ok.categoria(), tipoConteudo == null ? "application/octet-stream" : tipoConteudo,
                dados.length, ok.hash(), quem, LocalDateTime.now(relogio));
        anexos.guardar(a, dados);
        String titulo = repositorio.porId(processo).map(Processo::titulo).orElse(processo.toString());
        trilha.registrar(Evento.ANEXO, "anexou", "processo " + titulo, a.nome() + " (" + ConferenciaDeArquivo.tamanhoLegivel(a.tamanho()) + ")");
        return a;
    }
}

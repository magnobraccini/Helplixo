package helplixo.web.processo;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Converte o texto do editor rico do Helplixo desktop 0.5.0 (campo "stepsHtml") nos blocos do Helplixo Web.
 *
 * O editor antigo gera só parágrafos simples: {@code <p><b>Título</b><br>texto</p>}, às vezes com {@code <font size>}
 * e {@code <p align>}. Regras:
 * - parágrafo que começa em negrito e segue depois de uma quebra de linha: o negrito vira título e o resto, parágrafo;
 * - parágrafo todo em negrito: vira título;
 * - qualquer outro parágrafo: vira parágrafo de texto (o negrito no meio da frase se perde; o texto fica).
 * O HTML nunca vai para a tela: só o texto, sem marcas. Os ids dos blocos saem do id do processo e da posição,
 * então importar de novo gera os mesmos ids.
 */
public final class HtmlEmBlocos {

    private static final Pattern PARAGRAFO = Pattern.compile("(?is)<p\\b[^>]*>(.*?)</p\\s*>");
    private static final Pattern QUEBRA = Pattern.compile("(?i)<br\\s*/?>");
    private static final Pattern NEGRITO_NO_INICIO = Pattern.compile("(?is)^\\s*(?:<font\\b[^>]*>\\s*)*<(b|strong)\\b[^>]*>(.*?)</\\1\\s*>(.*)$");
    /** Fechamentos e aberturas de fonte que sobram entre o negrito e a quebra: {@code </font><font size="5"><br>}. */
    private static final Pattern SOBRA_DE_FONTE = Pattern.compile("(?i)^(\\s*</?font\\b[^>]*>)*\\s*");
    /** Parágrafo todo em negrito maior que isto é uma frase em destaque, não um título. */
    static final int MAXIMO_TITULO = 60;
    private static final Pattern MARCA =Pattern.compile("(?s)<[^>]*>");
    private static final Pattern ENTIDADE = Pattern.compile("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);");

    private HtmlEmBlocos() {}

    public static List<Processo.Bloco> converter(UUID processo, String html) {
        List<Processo.Bloco> blocos = new ArrayList<>();
        if (html == null || html.isBlank()) return blocos;
        List<String> paragrafos = new ArrayList<>();
        Matcher m = PARAGRAFO.matcher(html);
        int fim = 0;
        while (m.find()) {
            String antes = html.substring(fim, m.start());
            if (!texto(antes).isEmpty()) paragrafos.add(antes); // texto solto entre parágrafos não se perde
            paragrafos.add(m.group(1));
            fim = m.end();
        }
        if (!texto(html.substring(fim)).isEmpty()) paragrafos.add(html.substring(fim));

        for (String p : paragrafos) {
            Matcher n = NEGRITO_NO_INICIO.matcher(p);
            if (n.matches()) {
                String titulo = linha(n.group(2));
                String resto = n.group(3);
                String restoTexto = texto(resto);
                if (!titulo.isEmpty() && restoTexto.isEmpty()) {
                    // parágrafo todo em negrito: curto é título; frase longa fica parágrafo em negrito
                    if (titulo.length() <= MAXIMO_TITULO) adicionar(blocos, processo, Processo.TipoBloco.HEADING, titulo, false);
                    else adicionar(blocos, processo, Processo.TipoBloco.PARAGRAPH, titulo, true);
                    continue;
                }
                if (!titulo.isEmpty() && QUEBRA.matcher(SOBRA_DE_FONTE.matcher(resto).replaceFirst("")).lookingAt()) {
                    adicionar(blocos, processo, Processo.TipoBloco.HEADING, titulo, false);
                    adicionar(blocos, processo, Processo.TipoBloco.PARAGRAPH, restoTexto, false);
                    continue;
                }
            }
            String t = texto(p);
            if (!t.isEmpty()) adicionar(blocos, processo, Processo.TipoBloco.PARAGRAPH, t, false);
        }
        return blocos;
    }

    private static void adicionar(List<Processo.Bloco> blocos, UUID processo, Processo.TipoBloco tipo, String texto, boolean negrito) {
        UUID id = UUID.nameUUIDFromBytes((processo + "#" + blocos.size()).getBytes(StandardCharsets.UTF_8));
        blocos.add(new Processo.Bloco(id, tipo, texto, null, negrito, false, false));
    }

    /** O texto sem marcas: quebras viram linhas, espaços repetidos viram um. */
    static String texto(String html) {
        String comLinhas = QUEBRA.matcher(html).replaceAll("\n");
        String semMarcas = entidades(MARCA.matcher(comLinhas).replaceAll(""));
        List<String> linhas = new ArrayList<>();
        for (String l : semMarcas.split("\n")) {
            String limpa = l.replace(' ', ' ').replaceAll("[ \\t\\r]+", " ").trim();
            if (!limpa.isEmpty()) linhas.add(limpa);
        }
        return String.join("\n", linhas);
    }

    private static String linha(String html) {
        return texto(html).replace('\n', ' ').trim();
    }

    private static String entidades(String s) {
        Matcher m = ENTIDADE.matcher(s);
        StringBuilder saida = new StringBuilder();
        while (m.find()) {
            String e = m.group(1);
            String troca = switch (e) {
                case "quot" -> "\"";
                case "amp" -> "&";
                case "lt" -> "<";
                case "gt" -> ">";
                case "nbsp" -> " ";
                case "apos" -> "'";
                default -> {
                    try {
                        if (e.startsWith("#x")) yield new String(Character.toChars(Integer.parseInt(e.substring(2), 16)));
                        if (e.startsWith("#")) yield new String(Character.toChars(Integer.parseInt(e.substring(1))));
                    } catch (IllegalArgumentException ignorada) {
                        // número fora do Unicode: deixa como está
                    }
                    yield m.group();
                }
            };
            m.appendReplacement(saida, Matcher.quoteReplacement(troca));
        }
        m.appendTail(saida);
        return saida.toString();
    }
}

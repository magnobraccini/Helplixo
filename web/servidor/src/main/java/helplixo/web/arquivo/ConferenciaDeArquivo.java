package helplixo.web.arquivo;

import helplixo.web.RegraVioladaException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * As regras de todo arquivo enviado (processos, chamados, máquinas): tipo aceito, limite por tipo, nome, programa
 * disfarçado e imagem de verdade. Regras de negócio, tabela "Anexo | Limite". Quem chama soma as regras do dono
 * (limite por processo, chamado fechado...).
 */
public final class ConferenciaDeArquivo {

    public static final long MB = 1024 * 1024;
    public static final Set<String> IMAGENS = Set.of("png", "jpg", "jpeg", "gif", "webp");
    public static final Set<String> DOCUMENTOS = Set.of("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "txt", "csv");
    public static final Set<String> PACOTES = Set.of("zip", "7z", "rar");
    public static final Set<String> PROGRAMAS = Set.of("exe", "msi", "bat", "cmd", "ps1", "vbs", "js");
    public static final long LIMITE_IMAGEM = 10 * MB, LIMITE_DOCUMENTO = 25 * MB, LIMITE_PACOTE = 100 * MB, LIMITE_TOTAL = 200 * MB;
    public static final int MAXIMO_NOME = 150;

    /** O que sai da conferência: o nome limpo (sem pastas), a categoria e o hash SHA-256 do conteúdo. */
    public record Conferido(String nome, String categoria, String hash) {}

    private ConferenciaDeArquivo() {}

    /**
     * Confere o arquivo. maximoArquivo só diminui os limites por tipo (demonstração na nuvem); Long.MAX_VALUE = os normais.
     * Erro de regra: RegraVioladaException (422) com uma mensagem só.
     */
    public static Conferido conferir(String nomeOriginal, byte[] dados, long maximoArquivo) {
        String nome = nomeOriginal == null ? "" : nomeOriginal.replace('\\', '/');
        nome = nome.substring(nome.lastIndexOf('/') + 1).trim();
        String ext = nome.contains(".") ? nome.substring(nome.lastIndexOf('.') + 1).toLowerCase() : "";
        long tamanho = dados.length;
        String categoria;
        long limite;
        if (IMAGENS.contains(ext)) { categoria = "imagem"; limite = LIMITE_IMAGEM; }
        else if (DOCUMENTOS.contains(ext)) { categoria = "documento"; limite = LIMITE_DOCUMENTO; }
        else if (PACOTES.contains(ext)) { categoria = "pacote"; limite = LIMITE_PACOTE; }
        else { categoria = null; limite = 0; }
        limite = Math.min(limite, maximoArquivo);
        String erro = null;
        if (nome.isEmpty() || tamanho == 0) erro = "Escolha um arquivo (ele não pode estar vazio).";
        else if (PROGRAMAS.contains(ext)) erro = "Programas (." + ext + ") só podem ser anexados dentro de um .zip.";
        else if (categoria == null) erro = "Tipo de arquivo não aceito (." + ext + "). Aceitos: imagens, documentos e pacotes .zip, .7z, .rar.";
        else if (tamanho > limite) erro = nome + " passa do limite de " + (limite / MB) + " MB para "
                + Map.of("imagem", "imagens", "documento", "documentos", "pacote", "pacotes").get(categoria) + ".";
        else if (nome.length() > MAXIMO_NOME) erro = "O nome do arquivo passa de " + MAXIMO_NOME + " letras. Renomeie antes de enviar.";
        else if (programaDisfarcado(dados)) erro = nome + " é um programa com outra extensão. Programas só podem ser anexados dentro de um .zip.";
        else if (categoria.equals("imagem") && !imagemDeVerdade(ext, dados)) erro = nome + " não é uma imagem ." + ext + " de verdade (o conteúdo não confere com a extensão).";
        if (erro != null) throw new RegraVioladaException(List.of(erro));
        return new Conferido(nome, categoria, sha256(dados));
    }

    /** "1,5 MB" ou "300 KB", para as mensagens. */
    public static String tamanhoLegivel(long bytes) {
        if (bytes >= MB) return String.format("%.1f MB", bytes / (double) MB).replace('.', ',');
        return Math.max(1, Math.round(bytes / 1024.0)) + " KB";
    }

    /** Os primeiros bytes de um programa do Windows ("MZ") ou do Linux (ELF), seja qual for a extensão. */
    static boolean programaDisfarcado(byte[] d) {
        boolean windows = d.length >= 2 && d[0] == 'M' && d[1] == 'Z';
        boolean linux = d.length >= 4 && d[0] == 0x7F && d[1] == 'E' && d[2] == 'L' && d[3] == 'F';
        return windows || linux;
    }

    /** A "assinatura" no começo do arquivo confere com a extensão (um .png precisa começar como PNG). */
    static boolean imagemDeVerdade(String ext, byte[] d) {
        return switch (ext) {
            case "png" -> comeca(d, 0x89, 'P', 'N', 'G');
            case "jpg", "jpeg" -> comeca(d, 0xFF, 0xD8, 0xFF);
            case "gif" -> comeca(d, 'G', 'I', 'F', '8');
            case "webp" -> comeca(d, 'R', 'I', 'F', 'F') && d.length >= 12 && d[8] == 'W' && d[9] == 'E' && d[10] == 'B' && d[11] == 'P';
            default -> false;
        };
    }

    private static boolean comeca(byte[] d, int... inicio) {
        if (d.length < inicio.length) return false;
        for (int i = 0; i < inicio.length; i++) {
            if ((d[i] & 0xFF) != inicio[i]) return false;
        }
        return true;
    }

    private static String sha256(byte[] dados) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(dados));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

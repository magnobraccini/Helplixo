package helplixo.web.estoque;

import helplixo.web.Cargos;
import helplixo.web.Limites;
import helplixo.web.RegraVioladaException;
import helplixo.web.banco.Transacao;
import helplixo.web.estoque.Estoque.Deposito;
import helplixo.web.estoque.Estoque.Item;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Cópia do sistema de estoque atual para o novo (preparada; a transferência real espera a autorização).
 *
 * Entra uma planilha salva como CSV (separador ";" ou ","; UTF-8 ou o padrão do Excel no Windows), com o cabeçalho:
 *   codigo;nome;categoria;unidade;deposito;quantidade;minimo;custo
 * - Item que ainda não existe é cadastrado; o que já existe precisa ter o mesmo nome.
 * - Quantidade maior que zero vira o movimento "Saldo inicial" ("Cópia do sistema atual"), pelo custo da linha.
 * - Mínimo maior que zero é gravado no depósito.
 *
 * Primeiro só confere (nada grava) e devolve o relatório; importar grava tudo numa transação só, pelas mesmas regras
 * do Estoque (EstoqueServico): se uma linha estiver errada, nada é gravado. Chefe de TI, em modo edição.
 */
@Service
public class ImportacaoEstoque {

    static final List<String> COLUNAS = List.of("codigo", "nome", "categoria", "unidade", "deposito", "quantidade", "minimo", "custo");
    static final int MAXIMO_LINHAS_ARQUIVO = 5000;

    private final EstoqueServico estoque;
    private final EstoqueRepositorio repositorio;
    private final Transacao transacao;

    public ImportacaoEstoque(EstoqueServico estoque, EstoqueRepositorio repositorio, Transacao transacao) {
        this.estoque = estoque;
        this.repositorio = repositorio;
        this.transacao = transacao;
    }

    /** Uma linha da planilha, já conferida. */
    public record LinhaImportada(int linha, String codigo, String nome, String categoria, String unidade, String deposito, int quantidade,
                                 int minimo, BigDecimal custo, boolean itemNovo) {}

    /** Por depósito: quantos itens e o valor (quantidade × custo) que entram. */
    public record TotalDeposito(String deposito, int itens, int unidades, BigDecimal valor) {}

    /** O que a conferência achou. gravado = true só depois de importar. */
    public record Relatorio(boolean gravado, int linhas, int itensNovos, int itensExistentes, List<TotalDeposito> depositos,
                            List<String> erros, List<String> avisos, List<LinhaImportada> conferidas) {}

    public Relatorio conferir(byte[] arquivo, String usuario, String cargo) {
        exigirChefe(usuario, cargo);
        return conferirTexto(texto(arquivo), cargo);
    }

    /** Confere e, sem nenhum erro, grava tudo junto. Com erro: 422 com a lista (nada gravado). */
    public Relatorio importar(byte[] arquivo, String usuario, String cargo) {
        exigirChefe(usuario, cargo);
        Relatorio r = conferirTexto(texto(arquivo), cargo);
        if (!r.erros().isEmpty()) throw new RegraVioladaException(r.erros());
        if (r.conferidas().isEmpty()) throw new RegraVioladaException(List.of("A planilha não tem nenhuma linha para copiar."));
        transacao.executar(() -> {
            for (LinhaImportada l : r.conferidas()) {
                if (l.itemNovo()) {
                    estoque.cadastrar(new EstoqueServico.PedidoItem(l.codigo(), l.nome(), l.categoria(), l.unidade(), List.of(), true), usuario, cargo);
                }
            }
            for (LinhaImportada l : r.conferidas()) {
                if (l.minimo() > 0) estoque.definirMinimo(l.codigo(), new EstoqueServico.PedidoMinimo(l.deposito(), l.minimo()), usuario, cargo);
            }
            Map<String, List<EstoqueServico.Linha>> porDeposito = new LinkedHashMap<>();
            for (LinhaImportada l : r.conferidas()) {
                if (l.quantidade() > 0) {
                    porDeposito.computeIfAbsent(l.deposito(), d -> new ArrayList<>()).add(new EstoqueServico.Linha(l.codigo(), l.quantidade(), l.custo()));
                }
            }
            porDeposito.forEach((deposito, linhas) -> {
                // o saldo inicial aceita até MAXIMO_LINHAS itens por vez
                for (int i = 0; i < linhas.size(); i += EstoqueServico.MAXIMO_LINHAS) {
                    estoque.registrarSaldoInicial(new EstoqueServico.PedidoSaldoInicial(deposito,
                            linhas.subList(i, Math.min(linhas.size(), i + EstoqueServico.MAXIMO_LINHAS))), usuario, cargo);
                }
            });
        });
        return new Relatorio(true, r.linhas(), r.itensNovos(), r.itensExistentes(), r.depositos(), List.of(), r.avisos(), r.conferidas());
    }

    // ================= conferência =================

    Relatorio conferirTexto(String texto, String cargo) {
        List<String> erros = new ArrayList<>();
        List<String> avisos = new ArrayList<>();
        List<String> linhasDoArquivo = texto.lines().toList();
        int cab = 0;
        while (cab < linhasDoArquivo.size() && linhasDoArquivo.get(cab).isBlank()) cab++;
        if (cab >= linhasDoArquivo.size()) {
            return relatorio(List.of(), List.of("A planilha está vazia."), avisos);
        }
        String cabecalho = linhasDoArquivo.get(cab);
        char separador = cabecalho.indexOf(';') >= 0 ? ';' : ',';
        List<String> nomes = dividir(cabecalho, separador).stream().map(ImportacaoEstoque::chave).toList();
        Map<String, Integer> coluna = new HashMap<>();
        for (int i = 0; i < nomes.size(); i++) coluna.putIfAbsent(nomes.get(i), i);
        List<String> faltam = COLUNAS.stream().filter(c -> !coluna.containsKey(c)).toList();
        if (!faltam.isEmpty()) {
            return relatorio(List.of(), List.of("Faltam colunas no cabeçalho: " + String.join(", ", faltam) + ". O cabeçalho é: "
                    + String.join(";", COLUNAS) + "."), avisos);
        }
        if (linhasDoArquivo.size() - cab - 1 > MAXIMO_LINHAS_ARQUIVO) {
            return relatorio(List.of(), List.of("No máximo " + MAXIMO_LINHAS_ARQUIVO + " linhas por planilha: divida em partes."), avisos);
        }

        Map<String, Deposito> depositos = new HashMap<>();
        for (Deposito d : repositorio.depositos()) depositos.put(d.nome().toLowerCase(Locale.ROOT), d);
        String setor = Cargos.setorDe(cargo);
        Map<String, LinhaImportada> novosPorCodigo = new HashMap<>();
        Map<String, String> codigoDoNome = new HashMap<>();
        for (Item i : repositorio.itens()) codigoDoNome.put(i.nome().toLowerCase(Locale.ROOT), i.codigo());
        Set<String> vistos = new HashSet<>();
        List<LinhaImportada> certas = new ArrayList<>();

        for (int n = cab + 1; n < linhasDoArquivo.size(); n++) {
            String bruta = linhasDoArquivo.get(n);
            if (bruta.isBlank()) continue;
            int numero = n + 1;
            List<String> campos = dividir(bruta, separador);
            String codigo = campo(campos, coluna, "codigo").toUpperCase(Locale.ROOT);
            String nome = campo(campos, coluna, "nome");
            String categoria = campo(campos, coluna, "categoria");
            String unidade = campo(campos, coluna, "unidade");
            String nomeDeposito = campo(campos, coluna, "deposito");
            List<String> daLinha = new ArrayList<>();

            if (!codigo.matches(EstoqueServico.CODIGO)) daLinha.add("o código \"" + codigo + "\" não serve (2 a 20 letras, números ou traços)");
            Optional<Item> existente = repositorio.item(codigo);
            LinhaImportada novoAntes = novosPorCodigo.get(codigo);
            if (existente.isPresent()) {
                if (!existente.get().nome().equalsIgnoreCase(nome)) {
                    daLinha.add("o código " + codigo + " já é do item " + existente.get().nome() + " (aqui está \"" + nome + "\")");
                }
                if (!existente.get().ativo()) daLinha.add("o item " + codigo + " está desativado");
            } else if (novoAntes != null) {
                if (!novoAntes.nome().equalsIgnoreCase(nome) || !novoAntes.categoria().equals(categoria) || !novoAntes.unidade().equals(unidade)) {
                    daLinha.add("o código " + codigo + " aparece na linha " + novoAntes.linha() + " com outro nome, categoria ou unidade");
                }
            } else {
                if (nome.isEmpty()) daLinha.add("falta o nome");
                Limites.conferir(daLinha, nome, Limites.CURTO, "o nome");
                String dono = codigoDoNome.get(nome.toLowerCase(Locale.ROOT));
                if (dono != null && !dono.equals(codigo)) daLinha.add("já existe o item " + nome + " com o código " + dono);
                if (!Estoque.CATEGORIAS.contains(categoria)) daLinha.add("categoria \"" + categoria + "\" não existe (use: " + String.join(", ", Estoque.CATEGORIAS) + ")");
                if (!Estoque.UNIDADES.contains(unidade)) daLinha.add("unidade \"" + unidade + "\" não existe (use: " + String.join(", ", Estoque.UNIDADES) + ")");
            }

            Deposito deposito = depositos.get(nomeDeposito.toLowerCase(Locale.ROOT));
            if (deposito == null) daLinha.add("não encontrei o depósito \"" + nomeDeposito + "\" (cadastre antes de copiar)");
            else if (!deposito.ativo()) daLinha.add("o depósito " + deposito.nome() + " está desativado");
            else if (!deposito.setor().equals(setor)) daLinha.add("o depósito " + deposito.nome() + " é do setor " + deposito.setor());

            Integer quantidade = inteiro(campo(campos, coluna, "quantidade"));
            if (quantidade == null || quantidade < 0 || quantidade > EstoqueServico.MAXIMO_QUANTIDADE) daLinha.add("a quantidade é um número inteiro de 0 a "
                    + EstoqueServico.MAXIMO_QUANTIDADE);
            String textoMinimo = campo(campos, coluna, "minimo");
            Integer minimo = textoMinimo.isEmpty() ? Integer.valueOf(0) : inteiro(textoMinimo);
            if (minimo == null || minimo < 0 || minimo > EstoqueServico.MAXIMO_QUANTIDADE) daLinha.add("o mínimo é um número inteiro de 0 a "
                    + EstoqueServico.MAXIMO_QUANTIDADE);
            String textoCusto = campo(campos, coluna, "custo");
            BigDecimal custo = textoCusto.isEmpty() ? null : decimal(textoCusto);
            if (!textoCusto.isEmpty() && (custo == null || custo.signum() < 0 || custo.compareTo(new BigDecimal("10000000")) >= 0 || custo.scale() > 4)) {
                daLinha.add("o custo \"" + textoCusto + "\" não é um valor de 0 a 9.999.999,99");
            }
            if (deposito != null && !codigo.isEmpty() && !vistos.add(codigo + "|" + deposito.nome())) {
                daLinha.add("o item " + codigo + " já apareceu em " + deposito.nome() + "; junte as quantidades numa linha só");
            }
            if (deposito != null && existente.isPresent()
                    && repositorio.movimentosDoItem(codigo, Integer.MAX_VALUE).stream().anyMatch(m -> m.deposito().equals(deposito.nome()))) {
                daLinha.add("o item " + codigo + " já tem movimentos em " + deposito.nome() + " (o saldo inicial entra uma vez só)");
            }

            if (!daLinha.isEmpty()) {
                daLinha.forEach(e -> erros.add("Linha " + numero + ": " + e + "."));
                continue;
            }
            if (quantidade > 0 && custo == null) avisos.add("Linha " + numero + ": " + codigo + " entra sem custo (custo médio zero até a primeira compra).");
            LinhaImportada certa = new LinhaImportada(numero, codigo, existente.map(Item::nome).orElse(nome), existente.map(Item::categoria).orElse(categoria),
                    existente.map(Item::unidade).orElse(unidade), deposito.nome(), quantidade, minimo, custo, existente.isEmpty() && novoAntes == null);
            if (existente.isEmpty() && novoAntes == null) {
                novosPorCodigo.put(codigo, certa);
                codigoDoNome.put(nome.toLowerCase(Locale.ROOT), codigo);
            }
            certas.add(certa);
        }
        if (certas.isEmpty() && erros.isEmpty()) erros.add("A planilha não tem nenhuma linha para copiar.");
        return relatorio(certas, erros, avisos);
    }

    private static Relatorio relatorio(List<LinhaImportada> certas, List<String> erros, List<String> avisos) {
        Map<String, int[]> contagem = new LinkedHashMap<>();
        Map<String, BigDecimal> valores = new LinkedHashMap<>();
        for (LinhaImportada l : certas) {
            int[] c = contagem.computeIfAbsent(l.deposito(), d -> new int[2]);
            c[0]++;
            c[1] += l.quantidade();
            BigDecimal v = l.custo() == null ? BigDecimal.ZERO : l.custo().multiply(BigDecimal.valueOf(l.quantidade()));
            valores.merge(l.deposito(), v, BigDecimal::add);
        }
        List<TotalDeposito> totais = contagem.entrySet().stream()
                .map(e -> new TotalDeposito(e.getKey(), e.getValue()[0], e.getValue()[1], valores.get(e.getKey()).setScale(2, java.math.RoundingMode.HALF_UP)))
                .toList();
        long novos = certas.stream().filter(LinhaImportada::itemNovo).count();
        Set<String> codigosNovos = new HashSet<>(certas.stream().filter(LinhaImportada::itemNovo).map(LinhaImportada::codigo).toList());
        long existentes = certas.stream().map(LinhaImportada::codigo).filter(c -> !codigosNovos.contains(c)).distinct().count();
        return new Relatorio(false, certas.size(), (int) novos, (int) existentes, totais, List.copyOf(erros), List.copyOf(avisos), List.copyOf(certas));
    }

    // ================= leitura do arquivo =================

    /** UTF-8 (com ou sem BOM); se não for UTF-8 válido, o padrão do Excel no Windows. */
    static String texto(byte[] arquivo) {
        if (arquivo == null || arquivo.length == 0) return "";
        try {
            String s = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(arquivo)).toString();
            return s.startsWith("﻿") ? s.substring(1) : s;
        } catch (CharacterCodingException e) {
            return new String(arquivo, Charset.forName("windows-1252"));
        }
    }

    /** Divide uma linha do CSV, respeitando aspas ("Cabo; 305 m" fica num campo só; "" é uma aspa). */
    static List<String> dividir(String linha, char separador) {
        List<String> campos = new ArrayList<>();
        StringBuilder atual = new StringBuilder();
        boolean entreAspas = false;
        for (int i = 0; i < linha.length(); i++) {
            char c = linha.charAt(i);
            if (entreAspas) {
                if (c == '"' && i + 1 < linha.length() && linha.charAt(i + 1) == '"') {
                    atual.append('"');
                    i++;
                } else if (c == '"') {
                    entreAspas = false;
                } else {
                    atual.append(c);
                }
            } else if (c == '"') {
                entreAspas = true;
            } else if (c == separador) {
                campos.add(atual.toString().trim());
                atual.setLength(0);
            } else {
                atual.append(c);
            }
        }
        campos.add(atual.toString().trim());
        return campos;
    }

    private static String campo(List<String> campos, Map<String, Integer> coluna, String nome) {
        int i = coluna.get(nome);
        return i < campos.size() ? campos.get(i) : "";
    }

    /** "Depósito" → "deposito"; "Mínimo" → "minimo". */
    private static String chave(String s) {
        return java.text.Normalizer.normalize(s.trim().toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .replaceAll("[^a-z]", "");
    }

    private static Integer inteiro(String s) {
        String t = s.trim();
        if (t.matches("\\d{1,3}(\\.\\d{3})+")) t = t.replace(".", ""); // 1.500
        if (!t.matches("\\d{1,9}")) return null;
        return Integer.valueOf(t);
    }

    /** "389,90", "1.234,50" ou "389.90". */
    static BigDecimal decimal(String s) {
        String t = s.replace("R$", "").replace(" ", "").trim();
        if (t.contains(",")) t = t.replace(".", "").replace(',', '.');
        if (!t.matches("\\d{1,9}(\\.\\d{1,4})?")) return null;
        return new BigDecimal(t);
    }

    private static void exigirChefe(String usuario, String cargo) {
        if (!Cargos.existe(cargo) || usuario == null || usuario.isBlank()) {
            throw new RegraVioladaException(List.of("Informe quem está fazendo (nome e cargo)."));
        }
        if (!EstoqueServico.CHEFE.equals(cargo)) {
            throw new RegraVioladaException(List.of("O perfil " + cargo + " não copia o estoque do sistema atual: só o Chefe de TI."));
        }
    }
}

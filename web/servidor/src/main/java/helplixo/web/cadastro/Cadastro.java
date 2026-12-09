package helplixo.web.cadastro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.Resource;

/**
 * Um item de uma lista mestre (PROJECAO.md, fase 1, item 3): setor, problema, área ou ocorrência.
 * Regra do SAP: desativar, nunca apagar. O que já foi gravado em chamados guarda o texto e não muda.
 */
public record Cadastro(String lista, String nome, boolean ativo, int ordem) {

    public static final String SETOR = "setor";
    public static final String PROBLEMA = "problema";
    public static final String AREA = "area";
    public static final String OCORRENCIA = "ocorrencia";

    /** As listas, na ordem da tela, com o nome que aparece no Admin. */
    public static final Map<String, String> LISTAS = new LinkedHashMap<>();
    static {
        LISTAS.put(SETOR, "Setores");
        LISTAS.put(PROBLEMA, "Problemas");
        LISTAS.put(AREA, "Áreas");
        LISTAS.put(OCORRENCIA, "Ocorrências");
    }

    /** Lugares da máquina que não são setor e têm significado (InventarioServico.situacaoDoLocal): ficam fixos. */
    public static final List<String> LOCAIS_FIXOS = List.of("Depósito da TI", "Assistência técnica");

    /** As listas de exemplo (helplixo.dados.opcoes-chamado), para a primeira subida. */
    public static List<Cadastro> padrao(ObjectMapper json, Resource arquivo) {
        try (InputStream entrada = arquivo.getInputStream()) {
            JsonNode raiz = json.readTree(entrada);
            Map<String, String> campos = Map.of(SETOR, "setores", PROBLEMA, "problemas", AREA, "areas", OCORRENCIA, "ocorrencias");
            List<Cadastro> todos = new ArrayList<>();
            for (String lista : LISTAS.keySet()) {
                int ordem = 0;
                for (JsonNode n : raiz.path(campos.get(lista))) todos.add(new Cadastro(lista, n.asText().trim(), true, ordem++));
            }
            return todos;
        } catch (IOException e) {
            throw new UncheckedIOException("Não consegui ler as listas de exemplo: " + arquivo, e);
        }
    }
}

package helplixo.web.processo;

import com.fasterxml.jackson.databind.ObjectMapper;
import helplixo.web.banco.Transacao;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Cópia das pastas e dos processos do Helplixo desktop (0.5.0) para o banco, uma vez só.
 *
 * Liga com helplixo.importar.helplixo-desktop=file:C:/caminho/da/copia (a pasta "data", com folders.json e processes/).
 * Aponte sempre para uma CÓPIA local: a pasta da rede (G:) é só lida pelo Helplixo desktop e nunca é usada aqui.
 *
 * Regras (decididas com o Magno em 16/12/2026):
 * - itens apagados no Helplixo desktop não entram;
 * - os ids continuam os mesmos (os links e o histórico antigos continuam valendo);
 * - o texto do editor rico ("stepsHtml") vira blocos (HtmlEmBlocos);
 * - pasta cuja pasta-mãe foi apagada sobe para a primeira mãe que ficou (ou para a raiz);
 * - as pastas e processos de exemplo (ids 10000000-… e 20000000-…) são marcados como apagados, para não se misturarem;
 * - tudo numa transação só, e a cópia fica registrada na tabela importacao: ligar o servidor de novo não sobrescreve
 *   o que foi editado depois no Helplixo Web.
 * Roda antes da CargaInicial: com as tabelas já cheias, ela não coloca os processos de exemplo.
 */
@Component
@Profile("banco")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ImportacaoHelplixoDesktop implements ApplicationRunner {

    static final String NOME = "helplixo-desktop-processos";
    private static final Logger log = LoggerFactory.getLogger(ImportacaoHelplixoDesktop.class);
    /** A mesma trava da CargaInicial: as duas nunca rodam ao mesmo tempo. */
    private static final long TRAVA = 4_842_001L;

    private final JdbcClient sql;
    private final Transacao transacao;
    private final ObjectMapper json;
    private final ProcessoRepositorio processos;
    private final String origem;

    public ImportacaoHelplixoDesktop(JdbcClient sql, Transacao transacao, ObjectMapper json, ProcessoRepositorio processos,
                                     @Value("${helplixo.importar.helplixo-desktop:}") String origem) {
        this.sql = sql;
        this.transacao = transacao;
        this.json = json;
        this.processos = processos;
        this.origem = origem == null ? "" : origem.trim();
    }

    /** O que a cópia fez, para o log e para a tabela importacao. */
    public record Resumo(int pastas, int processos, int processosSemPasta, int pastasLidas, int processosLidos, int exemplosApagados) {
        String texto() {
            return "pastas: " + pastas + " de " + pastasLidas + " lidas; processos: " + processos + " de " + processosLidos + " lidos"
                    + (processosSemPasta > 0 ? " (" + processosSemPasta + " sem pasta)" : "") + "; exemplos marcados como apagados: " + exemplosApagados;
        }
    }

    @Override
    public void run(ApplicationArguments args) {
        if (origem.isEmpty()) return;
        transacao.executar(this::importar);
    }

    void importar() {
        sql.sql("select count(*) from (select pg_advisory_xact_lock(" + TRAVA + ")) t").query(Long.class).single();
        if (sql.sql("select exists (select 1 from importacao where nome = :n)").param("n", NOME).query(Boolean.class).single()) {
            log.info("Cópia do Helplixo desktop já foi feita antes: nada a fazer. Tire helplixo.importar.helplixo-desktop da configuração.");
            return;
        }
        ProcessoRepositorioMemoria fonte = new ProcessoRepositorioMemoria(json, origem);
        Resumo r = copiar(fonte.todasAsPastas(), fonte.todosOsProcessos());
        sql.sql("insert into importacao (nome, origem, em, resumo) values (:n, :o, :em, :r)")
                .param("n", NOME).param("o", origem).param("em", LocalDateTime.now()).param("r", r.texto()).update();
        log.info("Cópia do Helplixo desktop feita. " + r.texto());
    }

    Resumo copiar(List<Pasta> todasAsPastas, List<Processo> todosOsProcessos) {
        List<Processo> vivos = todosOsProcessos.stream().filter(p -> !p.apagado()).toList();
        if (vivos.isEmpty()) {
            throw new IllegalStateException("Não achei nenhum processo em " + origem + " (confira se é a pasta \"data\" do Helplixo desktop).");
        }
        Map<UUID, Pasta> porId = new LinkedHashMap<>();
        todasAsPastas.forEach(p -> porId.put(p.id(), p));
        List<Pasta> pastas = new ArrayList<>();
        for (Pasta p : todasAsPastas) {
            if (p.apagada()) continue;
            pastas.add(new Pasta(p.id(), maeQueFicou(p.pastaPai(), porId), p.nome(), p.descricao(), p.visivel(), false, p.ordem()));
        }
        Set<UUID> idsPastas = new HashSet<>(pastas.stream().map(Pasta::id).toList());

        int exemplos = sql.sql("update processo set apagado = true where id::text like '20000000-0000-0000-0000-%' and not apagado").update()
                + sql.sql("update pasta set apagada = true where id::text like '10000000-0000-0000-0000-%' and not apagada").update();

        for (Pasta p : pastas) {
            sql.sql("insert into pasta (id, pasta_pai, nome, descricao, visivel, ordem, apagada) values (:id, :pai, :nome, :descricao, :visivel, :ordem, false) "
                            + "on conflict (id) do update set pasta_pai = excluded.pasta_pai, nome = excluded.nome, descricao = excluded.descricao, "
                            + "visivel = excluded.visivel, ordem = excluded.ordem, apagada = false")
                    .param("id", p.id()).param("pai", p.pastaPai()).param("nome", p.nome()).param("descricao", p.descricao())
                    .param("visivel", p.visivel()).param("ordem", p.ordem())
                    .update();
        }
        int semPasta = 0;
        for (Processo p : vivos) {
            UUID pasta = p.pasta() != null && idsPastas.contains(p.pasta()) ? p.pasta() : maeQueFicou(p.pasta(), porId);
            if (pasta == null) semPasta++;
            processos.salvar(new Processo(p.id(), pasta, p.titulo(), p.descricao(), p.objetivo(), p.preRequisitos(), p.responsavel(),
                    p.categoria(), p.tags(), p.passos(), p.conteudo(), p.observacoes(), p.links(), p.criadoEm(), p.atualizadoEm(),
                    p.arquivado(), false));
        }
        return new Resumo(pastas.size(), vivos.size(), semPasta, todasAsPastas.size(), todosOsProcessos.size(), exemplos);
    }

    /** A primeira pasta, subindo a partir desta, que não foi apagada (null = raiz). */
    private static UUID maeQueFicou(UUID id, Map<UUID, Pasta> porId) {
        UUID atual = id;
        for (int guarda = 0; atual != null && guarda < 50; guarda++) { // guarda: evita laço se o arquivo tiver um ciclo
            Pasta p = porId.get(atual);
            if (p == null) return null;
            if (!p.apagada()) return p.id();
            atual = p.pastaPai();
        }
        return null;
    }
}

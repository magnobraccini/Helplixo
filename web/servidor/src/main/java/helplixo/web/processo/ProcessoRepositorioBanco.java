package helplixo.web.processo;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Pastas e processos no PostgreSQL (perfil "banco"). O conteúdo (os blocos), os passos antigos, as tags e os links
 * ficam em colunas jsonb: são listas que só fazem sentido junto com o processo.
 * As imagens continuam lidas da pasta de dados (só leitura).
 */
@Repository
@Profile("banco")
public class ProcessoRepositorioBanco implements ProcessoRepositorio {

    private static final TypeReference<List<String>> TEXTOS = new TypeReference<>() {};
    private static final TypeReference<List<Processo.Bloco>> BLOCOS = new TypeReference<>() {};
    private static final TypeReference<List<Processo.Passo>> PASSOS = new TypeReference<>() {};

    private final JdbcClient sql;
    private final ObjectMapper json;
    private final PastaDeDados dados;

    public ProcessoRepositorioBanco(JdbcClient sql, ObjectMapper json, @Value("${helplixo.dados.processos}") String raiz) {
        this.sql = sql;
        this.json = json;
        this.dados = new PastaDeDados(raiz);
    }

    @Override
    public List<Pasta> pastas() {
        return sql.sql("select * from pasta where not apagada and coalesce(visivel, true) order by ordem, nome")
                .query(ProcessoRepositorioBanco::pasta).list();
    }

    @Override
    public List<Processo> processos() {
        return sql.sql("select * from processo where not apagado and not arquivado order by titulo").query(this::processo).list();
    }

    @Override
    public Optional<Processo> porId(UUID id) {
        return sql.sql("select * from processo where id = :id and not apagado and not arquivado").param("id", id).query(this::processo).optional();
    }

    @Override
    public void salvar(Processo p) {
        sql.sql("insert into processo (id, pasta, titulo, descricao, objetivo, pre_requisitos, responsavel, categoria, observacoes, links, tags, "
                        + "conteudo, passos, criado_em, atualizado_em, arquivado, apagado) values (:id, :pasta, :titulo, :descricao, :objetivo, "
                        + ":preRequisitos, :responsavel, :categoria, :observacoes, cast(:links as jsonb), cast(:tags as jsonb), "
                        + "cast(:conteudo as jsonb), cast(:passos as jsonb), :criadoEm, :atualizadoEm, :arquivado, :apagado) "
                        + "on conflict (id) do update set pasta = excluded.pasta, titulo = excluded.titulo, descricao = excluded.descricao, "
                        + "objetivo = excluded.objetivo, pre_requisitos = excluded.pre_requisitos, responsavel = excluded.responsavel, "
                        + "categoria = excluded.categoria, observacoes = excluded.observacoes, links = excluded.links, tags = excluded.tags, "
                        + "conteudo = excluded.conteudo, passos = excluded.passos, criado_em = excluded.criado_em, "
                        + "atualizado_em = excluded.atualizado_em, arquivado = excluded.arquivado, apagado = excluded.apagado")
                .param("id", p.id()).param("pasta", p.pasta()).param("titulo", p.titulo()).param("descricao", p.descricao())
                .param("objetivo", p.objetivo()).param("preRequisitos", p.preRequisitos()).param("responsavel", p.responsavel())
                .param("categoria", p.categoria()).param("observacoes", p.observacoes()).param("links", emJson(p.links()))
                .param("tags", emJson(p.tags())).param("conteudo", emJson(p.conteudo())).param("passos", emJson(p.passos()))
                .param("criadoEm", p.criadoEm()).param("atualizadoEm", p.atualizadoEm()).param("arquivado", p.arquivado())
                .param("apagado", p.apagado())
                .update();
    }

    @Override
    public void adicionar(Pasta p) {
        sql.sql("insert into pasta (id, pasta_pai, nome, descricao, visivel, ordem, apagada) values (:id, :pai, :nome, :descricao, :visivel, :ordem, :apagada)")
                .param("id", p.id()).param("pai", p.pastaPai()).param("nome", p.nome()).param("descricao", p.descricao())
                .param("visivel", p.visivel()).param("ordem", p.ordem()).param("apagada", p.apagada())
                .update();
    }

    @Override
    public Optional<Pasta> pasta(UUID id) {
        if (id == null) return Optional.empty();
        return sql.sql("select * from pasta where id = :id").param("id", id).query(ProcessoRepositorioBanco::pasta).optional();
    }

    @Override
    public Optional<Resource> arquivo(String caminho) {
        return dados.arquivo(caminho);
    }

    // ---------- conversões ----------

    private static Pasta pasta(ResultSet r, int i) throws SQLException {
        return new Pasta(r.getObject("id", UUID.class), r.getObject("pasta_pai", UUID.class), r.getString("nome"), r.getString("descricao"),
                (Boolean) r.getObject("visivel"), r.getBoolean("apagada"), r.getInt("ordem"));
    }

    private Processo processo(ResultSet r, int i) throws SQLException {
        return new Processo(r.getObject("id", UUID.class), r.getObject("pasta", UUID.class), r.getString("titulo"), r.getString("descricao"),
                r.getString("objetivo"), r.getString("pre_requisitos"), r.getString("responsavel"), r.getString("categoria"),
                deJson(r.getString("tags"), TEXTOS), deJson(r.getString("passos"), PASSOS), deJson(r.getString("conteudo"), BLOCOS),
                r.getString("observacoes"), deJson(r.getString("links"), TEXTOS), r.getObject("criado_em", LocalDateTime.class),
                r.getObject("atualizado_em", LocalDateTime.class), r.getBoolean("arquivado"), r.getBoolean("apagado"));
    }

    private String emJson(Object valor) {
        try {
            return json.writeValueAsString(valor);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Não consegui converter para JSON", e);
        }
    }

    private <T> T deJson(String texto, TypeReference<T> tipo) {
        try {
            return json.readValue(texto == null ? "[]" : texto, tipo);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("JSON inválido no banco", e);
        }
    }
}

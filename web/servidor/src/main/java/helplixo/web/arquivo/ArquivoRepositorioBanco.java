package helplixo.web.arquivo;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Arquivos com o banco (perfil "banco"), como os anexos dos processos: a ficha vai para a tabela arquivo; o conteúdo vai
 * para a pasta helplixo.anexos.pasta (com o id como nome) ou, com helplixo.anexos.onde=banco (nuvem), para arquivo_conteudo.
 */
@Repository
@Profile("banco")
public class ArquivoRepositorioBanco implements ArquivoRepositorio {

    private static final Logger LOG = LoggerFactory.getLogger(ArquivoRepositorioBanco.class);

    private final JdbcClient sql;
    private final Path pasta;
    private final boolean noBanco;

    public ArquivoRepositorioBanco(JdbcClient sql, @Value("${helplixo.anexos.pasta}") String pasta,
                                   @Value("${helplixo.anexos.onde:pasta}") String onde) {
        this.sql = sql;
        this.noBanco = onde.equals("banco");
        this.pasta = Path.of(pasta).toAbsolutePath().normalize();
    }

    @Override
    public List<Arquivo> doDono(String dono, String donoId) {
        return sql.sql("select * from arquivo where dono = :d and dono_id = :i order by em, nome").param("d", dono).param("i", donoId)
                .query(ArquivoRepositorioBanco::ficha).list();
    }

    @Override
    public Optional<Arquivo> porId(String dono, String donoId, UUID id) {
        return sql.sql("select * from arquivo where dono = :d and dono_id = :i and id = :id").param("d", dono).param("i", donoId)
                .param("id", id).query(ArquivoRepositorioBanco::ficha).optional();
    }

    @Override
    public byte[] conteudo(UUID id) {
        if (noBanco) {
            return sql.sql("select conteudo from arquivo_conteudo where arquivo = :id").param("id", id)
                    .query((r, i) -> r.getBytes("conteudo")).optional().orElse(null);
        }
        Path arquivo = pasta.resolve(id.toString());
        try {
            return Files.exists(arquivo) ? Files.readAllBytes(arquivo) : null;
        } catch (IOException e) {
            throw new UncheckedIOException("Não consegui ler o arquivo " + id, e);
        }
    }

    /** Grava o conteúdo e depois a ficha. Se a ficha falhar, o banco desfaz e o arquivo da pasta é apagado. */
    @Override
    @Transactional
    public void guardar(Arquivo a, byte[] conteudo) {
        if (noBanco) {
            gravarFicha(a);
            sql.sql("insert into arquivo_conteudo (arquivo, conteudo) values (:id, :c)").param("id", a.id()).param("c", conteudo).update();
            return;
        }
        Path destino = pasta.resolve(a.id().toString());
        try {
            Files.createDirectories(pasta);
            Files.write(destino, conteudo);
            gravarFicha(a);
        } catch (IOException e) {
            throw new UncheckedIOException("Não consegui gravar o arquivo " + a.nome(), e);
        } catch (RuntimeException e) {
            apagarDaPasta(a.id());
            throw e;
        }
    }

    /** Apaga a ficha (e o conteúdo no banco, em cascata) e depois o arquivo da pasta. */
    @Override
    @Transactional
    public void apagar(UUID id) {
        sql.sql("delete from arquivo where id = :id").param("id", id).update();
        if (!noBanco) apagarDaPasta(id);
    }

    private void apagarDaPasta(UUID id) {
        try {
            Files.deleteIfExists(pasta.resolve(id.toString()));
        } catch (IOException e) {
            // fica um arquivo órfão na pasta; sem a ficha, ninguém o acessa
            LOG.warn("Não consegui apagar o arquivo {} da pasta: {}", id, e.getMessage());
        }
    }

    private void gravarFicha(Arquivo a) {
        sql.sql("insert into arquivo (id, dono, dono_id, nome, categoria, tipo_conteudo, tamanho, hash, quem, em) "
                        + "values (:id, :dono, :donoId, :nome, :categoria, :tipo, :tamanho, :hash, :quem, :em)")
                .param("id", a.id()).param("dono", a.dono()).param("donoId", a.donoId()).param("nome", a.nome())
                .param("categoria", a.categoria()).param("tipo", a.tipoConteudo()).param("tamanho", a.tamanho()).param("hash", a.hash())
                .param("quem", a.quem()).param("em", a.em())
                .update();
    }

    private static Arquivo ficha(ResultSet r, int i) throws SQLException {
        return new Arquivo(r.getObject("id", UUID.class), r.getString("dono"), r.getString("dono_id"), r.getString("nome"),
                r.getString("categoria"), r.getString("tipo_conteudo"), r.getLong("tamanho"), r.getString("hash"), r.getString("quem"),
                r.getObject("em", LocalDateTime.class));
    }
}

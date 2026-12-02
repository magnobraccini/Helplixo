package helplixo.web.processo;

import helplixo.web.processo.ProcessoEdicaoServico.Anexo;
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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Anexos com o banco (perfil "banco"): a ficha vai para a tabela anexo; o arquivo vai para helplixo.anexos.pasta,
 * com o id como nome (nunca o nome enviado, que poderia ter "..\" ou caracteres estranhos).
 * Com helplixo.anexos.onde=banco, o arquivo vai para a tabela anexo_conteudo: é o caso da nuvem, onde o disco é apagado.
 */
@Repository
@Profile("banco")
public class AnexoRepositorioBanco implements AnexoRepositorio {

    private final JdbcClient sql;
    private final Path pasta;
    private final boolean noBanco;

    public AnexoRepositorioBanco(JdbcClient sql, @Value("${helplixo.anexos.pasta}") String pasta,
                                @Value("${helplixo.anexos.onde:pasta}") String onde) {
        this.sql = sql;
        if (!onde.equals("pasta") && !onde.equals("banco")) {
            throw new IllegalArgumentException("helplixo.anexos.onde deve ser pasta ou banco, e não: " + onde);
        }
        this.noBanco = onde.equals("banco");
        this.pasta = Path.of(pasta).toAbsolutePath().normalize();
    }

    @Override
    public List<Anexo> anexosDe(UUID processo) {
        return sql.sql("select * from anexo where processo = :p order by em, nome").param("p", processo).query(AnexoRepositorioBanco::ficha).list();
    }

    @Override
    public Optional<Anexo> anexo(UUID processo, UUID id) {
        return sql.sql("select * from anexo where processo = :p and id = :id").param("p", processo).param("id", id)
                .query(AnexoRepositorioBanco::ficha).optional();
    }

    @Override
    public byte[] conteudo(UUID anexo) {
        if (noBanco) {
            return sql.sql("select conteudo from anexo_conteudo where anexo = :id").param("id", anexo)
                    .query((r, i) -> r.getBytes("conteudo")).optional().orElse(null);
        }
        Path arquivo = pasta.resolve(anexo.toString());
        try {
            return Files.exists(arquivo) ? Files.readAllBytes(arquivo) : null;
        } catch (IOException e) {
            throw new UncheckedIOException("Não consegui ler o anexo " + anexo, e);
        }
    }

    /** Grava o arquivo e depois a ficha. Se a ficha falhar, o banco desfaz e o arquivo é apagado. */
    @Override
    @Transactional
    public void guardar(Anexo a, byte[] conteudo) {
        if (noBanco) {
            gravarFicha(a);
            sql.sql("insert into anexo_conteudo (anexo, conteudo) values (:id, :c)").param("id", a.id()).param("c", conteudo).update();
            return;
        }
        Path arquivo = pasta.resolve(a.id().toString());
        try {
            Files.createDirectories(pasta);
            Files.write(arquivo, conteudo);
            gravarFicha(a);
        } catch (IOException e) {
            throw new UncheckedIOException("Não consegui gravar o anexo " + a.nome(), e);
        } catch (RuntimeException e) {
            try {
                Files.deleteIfExists(arquivo);
            } catch (IOException ignorado) {
                // fica um arquivo órfão; a ficha não existe, então ninguém o acessa
            }
            throw e;
        }
    }

    private void gravarFicha(Anexo a) {
        sql.sql("insert into anexo (id, processo, nome, categoria, tipo_conteudo, tamanho, hash, quem, em) "
                        + "values (:id, :processo, :nome, :categoria, :tipo, :tamanho, :hash, :quem, :em)")
                .param("id", a.id()).param("processo", a.processo()).param("nome", a.nome()).param("categoria", a.categoria())
                .param("tipo", a.tipoConteudo()).param("tamanho", a.tamanho()).param("hash", a.hash()).param("quem", a.quem())
                .param("em", a.em())
                .update();
    }

    private static Anexo ficha(ResultSet r, int i) throws SQLException {
        return new Anexo(r.getObject("id", UUID.class), r.getObject("processo", UUID.class), r.getString("nome"), r.getString("categoria"),
                r.getString("tipo_conteudo"), r.getLong("tamanho"), r.getString("hash"), r.getString("quem"), r.getObject("em", LocalDateTime.class));
    }
}

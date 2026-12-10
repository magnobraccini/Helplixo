package helplixo.web.banco;

import com.fasterxml.jackson.databind.ObjectMapper;
import helplixo.web.cadastro.Cadastro;
import helplixo.web.cadastro.CadastroRepositorio;
import helplixo.web.calendario.MarcacaoRepositorio;
import helplixo.web.calendario.MarcacaoRepositorioMemoria;
import helplixo.web.chamado.ChamadoRepositorio;
import helplixo.web.chamado.ChamadoRepositorioMemoria;
import helplixo.web.contato.ContatoRepositorio;
import helplixo.web.contato.ContatoRepositorioMemoria;
import helplixo.web.estoque.EstoqueRepositorio;
import helplixo.web.estoque.ExemploEstoque;
import helplixo.web.inventario.MaquinaRepositorio;
import helplixo.web.inventario.MaquinaRepositorioMemoria;
import helplixo.web.login.ContaRepositorioMemoria;
import helplixo.web.processo.ProcessoRepositorio;
import helplixo.web.processo.ProcessoRepositorioMemoria;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Perfil "banco": na primeira vez (tabelas vazias), copia os dados de exemplo de dados-teste/ para o banco.
 * Cada grupo só é carregado se a tabela principal dele estiver vazia: nada que já está no banco é sobrescrito.
 * A ordem importa por causa das ligações (chaves estrangeiras): máquinas → chamados → movimentações.
 * Tudo numa transação só: ou carrega tudo, ou nada.
 */
@Component
@Profile("banco")
public class CargaInicial implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CargaInicial.class);
    /** Número qualquer, fixo, que identifica a trava da carga inicial no PostgreSQL. */
    static final long TRAVA_DA_CARGA = 4_842_001L;

    private final JdbcClient sql;
    private final Transacao transacao;
    private final ObjectMapper json;
    private final MaquinaRepositorio maquinas;
    private final ChamadoRepositorio chamados;
    private final ContatoRepositorio contatos;
    private final MarcacaoRepositorio marcacoes;
    private final ProcessoRepositorio processos;
    private final CadastroRepositorio cadastros;
    private final Resource arquivoOpcoes;
    private final Resource usuarios, arquivoChamados, arquivoMaquinas, arquivoMovimentacoes, arquivoContatos, arquivoMarcacoes;
    private final String raizProcessos;
    private final EstoqueRepositorio estoque;
    private final Resource arquivoEstoque;

    public CargaInicial(JdbcClient sql, Transacao transacao, ObjectMapper json, MaquinaRepositorio maquinas, ChamadoRepositorio chamados,
                        ContatoRepositorio contatos, MarcacaoRepositorio marcacoes, ProcessoRepositorio processos,
                        @Value("${helplixo.dados.usuarios}") Resource usuarios,
                        @Value("${helplixo.dados.chamados}") Resource arquivoChamados,
                        @Value("${helplixo.dados.maquinas}") Resource arquivoMaquinas,
                        @Value("${helplixo.dados.movimentacoes}") Resource arquivoMovimentacoes,
                        @Value("${helplixo.dados.contatos}") Resource arquivoContatos,
                        @Value("${helplixo.dados.marcacoes}") Resource arquivoMarcacoes,
                        @Value("${helplixo.dados.processos}") String raizProcessos,
                        CadastroRepositorio cadastros, @Value("${helplixo.dados.opcoes-chamado}") Resource arquivoOpcoes,
                        EstoqueRepositorio estoque, @Value("${helplixo.dados.estoque}") Resource arquivoEstoque) {
        this.estoque = estoque;
        this.arquivoEstoque = arquivoEstoque;
        this.cadastros = cadastros;
        this.arquivoOpcoes = arquivoOpcoes;
        this.sql = sql;
        this.transacao = transacao;
        this.json = json;
        this.maquinas = maquinas;
        this.chamados = chamados;
        this.contatos = contatos;
        this.marcacoes = marcacoes;
        this.processos = processos;
        this.usuarios = usuarios;
        this.arquivoChamados = arquivoChamados;
        this.arquivoMaquinas = arquivoMaquinas;
        this.arquivoMovimentacoes = arquivoMovimentacoes;
        this.arquivoContatos = arquivoContatos;
        this.arquivoMarcacoes = arquivoMarcacoes;
        this.raizProcessos = raizProcessos;
    }

    @Override
    public void run(ApplicationArguments args) {
        transacao.executar(this::carregar);
    }

    void carregar() {
        // Na nuvem várias cópias do servidor podem ligar juntas no banco vazio. Esta trava faz uma esperar a outra
        // terminar (ela se solta sozinha no fim da transação); a que vem depois já encontra as tabelas cheias.
        sql.sql("select count(*) from (select pg_advisory_xact_lock(" + TRAVA_DA_CARGA + ")) t").query(Long.class).single();
        if (vazia("usuario")) {
            // só login, nome e cargo: a senha nunca vem do arquivo (vale a senha inicial até a pessoa trocar)
            ContaRepositorioMemoria.ler(json, usuarios).forEach(c -> sql.sql("insert into usuario (login, nome, cargo, email, administrador) values (:l, :n, :c, :e, :a)")
                    .param("l", c.login().toLowerCase()).param("n", c.nome()).param("c", c.cargo()).param("e", c.email())
                    .param("a", c.administrador()).update());
            log.info("Carga inicial: usuários de teste.");
        }
        boolean semMaquinas = vazia("maquina");
        MaquinaRepositorioMemoria exemploMaquinas = semMaquinas ? new MaquinaRepositorioMemoria(json, arquivoMaquinas, arquivoMovimentacoes) : null;
        if (semMaquinas) {
            exemploMaquinas.todas().forEach(maquinas::salvar);
            log.info("Carga inicial: máquinas de exemplo.");
        }
        if (vazia("chamado")) {
            new ChamadoRepositorioMemoria(json, arquivoChamados).todos().forEach(chamados::salvar);
            log.info("Carga inicial: chamados de exemplo.");
        }
        if (semMaquinas) {
            exemploMaquinas.movimentacoes().forEach(maquinas::registrar); // depois dos chamados: elas citam chamados
        }
        if (vazia("contato_interno") && vazia("contato_externo")) {
            ContatoRepositorioMemoria exemplo = new ContatoRepositorioMemoria(json, arquivoContatos);
            exemplo.internos().forEach(contatos::adicionar);
            exemplo.externos().forEach(contatos::adicionar);
            log.info("Carga inicial: contatos de exemplo.");
        }
        if (vazia("marcacao")) {
            new MarcacaoRepositorioMemoria(json, arquivoMarcacoes).todas().forEach(marcacoes::adicionar);
            log.info("Carga inicial: calendário de exemplo.");
        }
        if (vazia("cadastro")) {
            Cadastro.padrao(json, arquivoOpcoes).forEach(cadastros::adicionar);
            log.info("Carga inicial: listas de setores, problemas, áreas e ocorrências.");
        }
        if (vazia("pasta") && vazia("processo")) {
            ProcessoRepositorioMemoria exemplo = new ProcessoRepositorioMemoria(json, raizProcessos);
            exemplo.todasAsPastas().forEach(processos::adicionar);
            exemplo.todosOsProcessos().forEach(processos::salvar);
            log.info("Carga inicial: pastas e processos de " + raizProcessos + ".");
        }
        if (vazia("estoque_item")) {
            ExemploEstoque.carregar(json, arquivoEstoque, estoque);
            log.info("Carga inicial: itens de exemplo do estoque.");
        }
    }

    private boolean vazia(String tabela) {
        // o nome da tabela vem só deste arquivo (nunca de quem usa o sistema), então montar o texto aqui é seguro
        return !sql.sql("select exists (select 1 from " + tabela + ")").query(Boolean.class).single();
    }
}

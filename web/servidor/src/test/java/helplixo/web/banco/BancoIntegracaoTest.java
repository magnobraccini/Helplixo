package helplixo.web.banco;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import helplixo.web.arquivo.Arquivo;
import helplixo.web.arquivo.ArquivoRepositorio;
import helplixo.web.arquivo.ArquivoRepositorioBanco;
import helplixo.web.cadastro.Cadastro;
import helplixo.web.cadastro.CadastroRepositorioBanco;
import helplixo.web.chamado.Chamado;
import helplixo.web.chamado.ChamadoRepositorio;
import helplixo.web.chamado.StatusChamado;
import helplixo.web.edicao.ChaveEdicaoRepositorioBanco;
import helplixo.web.edicao.EdicaoServico;
import helplixo.web.inventario.MaquinaRepositorio;
import helplixo.web.login.AdministracaoServico;
import helplixo.web.login.SessaoServico;
import helplixo.web.processo.AnexoRepositorio;
import helplixo.web.processo.AnexoRepositorioBanco;
import helplixo.web.processo.Processo;
import helplixo.web.processo.ProcessoEdicaoServico.Anexo;
import helplixo.web.processo.ProcessoRepositorio;
import helplixo.web.tentativa.TentativaRepositorioBanco;
import helplixo.web.trilha.Evento;
import helplixo.web.trilha.EventoRepositorioBanco;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

/**
 * Integração com o PostgreSQL de teste (Docker, contêiner helplixo-banco), no banco SEPARADO helplixo_teste:
 * o banco que você usa no localhost (helplixo) nunca é tocado aqui.
 * Pulado quando o banco não está disponível (Docker desligado ou sem HELPLIXO_BANCO_SENHA), para o mvn test rodar em qualquer máquina.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:54322/helplixo_teste",
        "spring.flyway.clean-disabled=false",
        "helplixo.login.senha-inicial=senha-do-teste-unitario",
        "helplixo.anexos.pasta=${java.io.tmpdir}/helplixo-anexos-teste"})
@ActiveProfiles("banco")
@EnabledIf("bancoDisponivel")
class BancoIntegracaoTest {

    private static final String URL = "jdbc:postgresql://127.0.0.1:54322/helplixo_teste";

    static boolean bancoDisponivel() {
        String senha = System.getenv("HELPLIXO_BANCO_SENHA");
        if (senha == null || senha.isBlank()) return false;
        try (var conexao = DriverManager.getConnection(URL, "helplixo", senha)) {
            return conexao.isValid(2);
        } catch (Exception e) {
            return false;
        }
    }

    /** Cada execução começa do zero: apaga as tabelas de helplixo_teste e recria pelo Flyway (a carga inicial roda de novo). */
    @TestConfiguration
    static class ComecaDoZero {
        @Bean
        FlywayMigrationStrategy limparEMigrar() {
            return flyway -> {
                flyway.clean();
                flyway.migrate();
            };
        }
    }

    @Autowired
    ChamadoRepositorio chamados;
    @Autowired
    MaquinaRepositorio maquinas;
    @Autowired
    ProcessoRepositorio processos;
    @Autowired
    AnexoRepositorio anexos;
    @Autowired
    JdbcClient sql;
    @Autowired
    SessaoServico sessoes;
    @Autowired
    Transacao transacao;
    @Autowired
    AdministracaoServico admin;

    @Test
    void cargaInicialCopiaOsExemplos() {
        assertThat(chamados.porNumero("177456")).isPresent();
        assertThat(maquinas.porNSemin("ic21")).get().satisfies(m -> assertThat(m.softwares()).isNotEmpty());
        assertThat(maquinas.movimentacoesDe("IC21")).isNotNull();
        assertThat(processos.processos()).isNotEmpty();
        assertThat(sessoes.tecnicos()).contains("Magno", "Diego", "Rafael");
    }

    @Test
    void chamadoVoltaDoBancoIgualAoQueFoiGravado() {
        LocalDateTime t = LocalDateTime.of(2026, 12, 1, 9, 0);
        Chamado novo = chamados.adicionar(n -> new Chamado(n, "IC21", "Tributação - SEFAZ", "Fulana", "", "Impressora", "Não imprime.", "",
                "Magno", "Sup. Técnico", StatusChamado.EM_ANDAMENTO, "Normal", "Solicitação", false, t,
                List.of(new Chamado.Anotacao("Assumiu o chamado.", t.plusMinutes(5), "Magno"),
                        new Chamado.Anotacao("Fechado antes por Diego: troca do toner.", t.minusDays(1), "Diego")),
                null, "Lúcia (Triagem)"));
        assertThat(Long.parseLong(novo.numero())).isGreaterThan(177457);
        // igual campo a campo, e o andamento na ordem gravada (não na ordem das datas)
        assertThat(chamados.porNumero(novo.numero())).contains(novo);
        assertThat(chamados.proximoNumero()).isEqualTo(String.valueOf(Long.parseLong(novo.numero()) + 1));
    }

    /** Dois técnicos anotando no mesmo chamado ao mesmo tempo: com a trava, as duas anotações ficam (ninguém apaga a do outro). */
    @Test
    void travaDoChamadoNaoPerdeAnotacaoDeQuemGravaJunto() throws Exception {
        LocalDateTime t = LocalDateTime.of(2026, 12, 2, 9, 0);
        Chamado c = chamados.adicionar(n -> new Chamado(n, "", "Protocolo - SEAD", "Beltrano", "", "Outro", "Teste da trava.", "", "",
                "Redes", StatusChamado.EM_ANDAMENTO, "Baixa", "Solicitação", false, t, List.of(), null, ""));
        java.util.function.Function<String, java.util.concurrent.Callable<Object>> anotar = quem -> () ->
                chamados.comTrava(c.numero(), () -> {
                    Chamado atual = chamados.porNumero(c.numero()).orElseThrow();
                    try {
                        Thread.sleep(150); // segura a trava um pouco: o outro precisa esperar
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    var andamento = new java.util.ArrayList<>(atual.andamento());
                    andamento.add(new Chamado.Anotacao("Anotação de " + quem, t.plusHours(1), quem));
                    chamados.salvar(new Chamado(atual.numero(), "", "Protocolo - SEAD", "Beltrano", "", "Outro", "Teste da trava.", "", "",
                            "Redes", StatusChamado.EM_ANDAMENTO, "Baixa", "Solicitação", false, t, andamento, null, ""));
                    return null;
                });
        try (var dois = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            for (var f : dois.invokeAll(List.of(anotar.apply("Magno"), anotar.apply("Diego")))) f.get();
        }
        assertThat(chamados.porNumero(c.numero()).orElseThrow().andamento()).hasSize(2);
    }

    @Test
    void transacaoDesfazTudoQuandoAlgoFalhaNoMeio() {
        LocalDateTime t = LocalDateTime.of(2026, 12, 1, 10, 0);
        Chamado c = new Chamado("990001", "", "Protocolo - SEAD", "Beltrano", "", "Outro", "Teste.", "", "", "Redes",
                StatusChamado.ABERTO, "Baixa", "Solicitação", false, t, List.of(), null, "");
        assertThatThrownBy(() -> transacao.executar(() -> {
            chamados.salvar(c);
            throw new IllegalStateException("falha simulada depois de gravar");
        })).hasMessageContaining("falha simulada");
        assertThat(chamados.porNumero("990001")).isEmpty();
    }

    @Test
    void processoComBlocosETagsVoltaInteiro() {
        Processo p = new Processo(UUID.randomUUID(), null, "Trocar toner", "Passo a passo", null, null, "Magno", null, List.of("impressora", "toner"),
                List.of(), List.of(new Processo.Bloco(UUID.randomUUID(), Processo.TipoBloco.WARNING, "Desligue antes.", null, true, false, false)),
                null, List.of(), LocalDateTime.of(2026, 12, 1, 8, 0), LocalDateTime.of(2026, 12, 1, 8, 0), false, false);
        processos.salvar(p);
        assertThat(processos.porId(p.id())).contains(p);
    }

    @Test
    void anexoGuardaFichaNoBancoEArquivoNaPasta() {
        UUID processo = processos.processos().getFirst().id();
        byte[] conteudo = "conteúdo de teste".getBytes();
        Anexo a = new Anexo(UUID.randomUUID(), processo, "nota.txt", "documento", "text/plain", conteudo.length, "hash", "Magno",
                LocalDateTime.of(2026, 12, 1, 8, 0));
        anexos.guardar(a, conteudo);
        assertThat(anexos.anexo(processo, a.id())).contains(a);
        assertThat(anexos.conteudo(a.id())).isEqualTo(conteudo);
    }

    @Test
    void anexoTambemPodeFicarInteiroNoBanco() {
        AnexoRepositorio noBanco = new AnexoRepositorioBanco(sql, "pasta-que-nao-e-usada", "banco");
        UUID processo = processos.processos().getFirst().id();
        byte[] conteudo = {0, 1, 2, (byte) 255};
        Anexo a = new Anexo(UUID.randomUUID(), processo, "tela.png", "imagem", "image/png", conteudo.length, "hash", "Magno",
                LocalDateTime.of(2026, 12, 2, 8, 0));
        noBanco.guardar(a, conteudo);
        assertThat(noBanco.anexo(processo, a.id())).contains(a);
        assertThat(noBanco.conteudo(a.id())).isEqualTo(conteudo);
        assertThat(java.nio.file.Path.of("pasta-que-nao-e-usada")).doesNotExist();
    }

    /** Duas cópias do servidor no mesmo banco: a chave e a espera valem nas duas. */
    @Test
    void edicaoETentativasValemEmOutraCopiaDoServidor() {
        EdicaoServico a = copia();
        EdicaoServico b = copia();
        String chave = a.entrar("senha-do-teste-unitario", "10.0.0.1").chave();
        b.exigir(chave);
        b.sair(chave);
        assertThat(a.validaAte(chave)).isEmpty();
        for (int i = 0; i < 5; i++) {
            EdicaoServico vez = i % 2 == 0 ? a : b;
            assertThatThrownBy(() -> vez.entrar("errada", "10.0.0.2")).isInstanceOf(EdicaoServico.EntradaRecusada.class);
        }
        assertThatThrownBy(() -> b.entrar("senha-do-teste-unitario", "10.0.0.2")).hasMessageContaining("Muitas tentativas");
        assertThat(b.entrar("senha-do-teste-unitario", "10.0.0.3").chave()).isNotBlank();
        // um login enorme ou com caractere nulo não derruba o servidor
        assertThatThrownBy(() -> sessoes.entrar("x\0" + "y".repeat(5000), "errada")).isInstanceOf(SessaoServico.LoginRecusado.class);
    }

    private EdicaoServico copia() {
        return new EdicaoServico("senha-do-teste-unitario", 8, new ChaveEdicaoRepositorioBanco(sql), new TentativaRepositorioBanco(sql), Clock.systemUTC());
    }

    @Test
    void senhaTrocadaESessaoFicamNoBanco() {
        SessaoServico.Sessao s = sessoes.entrar("diego", "senha-do-teste-unitario");
        assertThat(sessoes.sessao(s.chave())).isPresent();
        sessoes.trocarSenha(s.usuario(), "senha-do-teste-unitario", "outra-senha-boa");
        assertThat(sessoes.entrar("diego", "outra-senha-boa").usuario().nome()).isEqualTo("Diego");
        assertThatThrownBy(() -> sessoes.entrar("diego", "senha-do-teste-unitario")).isInstanceOf(SessaoServico.LoginRecusado.class);
        sessoes.sair(s.chave());
        assertThat(sessoes.sessao(s.chave())).isEmpty();
    }

    @Test
    void administracaoGravaNoBancoContaNovaEDesativacao() {
        SessaoServico.Usuario rafael = sessoes.entrar("rafael", "senha-do-teste-unitario").usuario();
        assertThat(rafael.administrador()).isTrue();
        AdministracaoServico.ComSenha nova = admin.criar(new AdministracaoServico.PedidoConta("bia", "Bia", "Técnico", "bia@prefeitura.exemplo", false), rafael);
        SessaoServico.Sessao bia = sessoes.entrar("bia", nova.senhaTemporaria());
        assertThat(bia.usuario().trocarSenha()).isTrue();
        admin.desativar("bia", rafael);
        assertThat(sessoes.sessao(bia.chave())).isEmpty();
        assertThat(admin.listar()).anySatisfy(l -> {
            assertThat(l.login()).isEqualTo("bia");
            assertThat(l.ativo()).isFalse();
        });
    }

    @Test
    void arquivoDeChamadoNaPastaENoBanco() {
        String numero = chamados.porNumero("177457").orElseThrow().numero();
        for (ArquivoRepositorio repo : List.of(new ArquivoRepositorioBanco(sql, System.getProperty("java.io.tmpdir") + "/helplixo-anexos-teste", "pasta"),
                new ArquivoRepositorioBanco(sql, "pasta-que-nao-e-usada", "banco"))) {
            Arquivo a = new Arquivo(UUID.randomUUID(), Arquivo.CHAMADO, numero, "print.pdf", "documento", "application/pdf", 3, "abc",
                    "Diego", LocalDateTime.of(2026, 12, 9, 10, 0));
            repo.guardar(a, new byte[] {1, 2, 3});
            assertThat(repo.doDono(Arquivo.CHAMADO, numero)).extracting(Arquivo::id).contains(a.id());
            assertThat(repo.porId(Arquivo.MAQUINA, numero, a.id())).isEmpty();
            assertThat(repo.conteudo(a.id())).containsExactly(1, 2, 3);
            repo.apagar(a.id());
            assertThat(repo.porId(Arquivo.CHAMADO, numero, a.id())).isEmpty();
            assertThat(repo.conteudo(a.id())).isNull();
        }
    }

    @Test
    void trilhaSoAcrescentaNoBanco() {
        EventoRepositorioBanco trilha = new EventoRepositorioBanco(sql);
        trilha.guardar(new Evento(0, LocalDateTime.of(2026, 12, 9, 11, 0), "Rafael", "Chefe de TI", Evento.USUARIO, "criou o login", "joana", "cargo: Triagem"));
        trilha.guardar(new Evento(0, LocalDateTime.of(2026, 12, 9, 11, 5), "Lúcia", "Triagem", Evento.CALENDARIO, "marcou", "Reunião", null));
        List<Evento> todos = trilha.buscar(null, null, null, 10);
        assertThat(todos).extracting(Evento::acao).startsWith("marcou", "criou o login");
        assertThat(trilha.buscar(Evento.USUARIO, "JOANA", null, 10)).extracting(Evento::quem).containsExactly("Rafael");
        assertThat(trilha.buscar(null, null, todos.get(0).id(), 10)).extracting(Evento::acao).first().isEqualTo("criou o login");
        // ninguém altera nem apaga, nem o dono do banco
        assertThatThrownBy(() -> sql.sql("update evento set quem = 'outro'").update()).hasMessageContaining("não pode ser alterada");
        assertThatThrownBy(() -> sql.sql("delete from evento").update()).hasMessageContaining("não pode ser alterada");
        assertThatThrownBy(() -> sql.sql("truncate evento").update()).hasMessageContaining("não pode ser alterada");
    }

    @Test
    void cadastrosVemDaCargaInicialENaoRepetemNome() {
        CadastroRepositorioBanco cadastros = new CadastroRepositorioBanco(sql);
        assertThat(cadastros.todos()).extracting(Cadastro::nome).contains("Protocolo - SEAD", "Impressora", "Redes", "Solicitação");
        cadastros.adicionar(new Cadastro(Cadastro.SETOR, "Almoxarifado - SEAD", true, 99));
        cadastros.ativar(Cadastro.SETOR, "Almoxarifado - SEAD", false);
        assertThat(cadastros.todos()).filteredOn(c -> c.nome().equals("Almoxarifado - SEAD")).extracting(Cadastro::ativo).containsExactly(false);
        // o mesmo nome com outras maiúsculas: o índice do banco também recusa
        assertThatThrownBy(() -> cadastros.adicionar(new Cadastro(Cadastro.SETOR, "almoxarifado - sead", true, 100))).isInstanceOf(RuntimeException.class);
    }

    @Test
    void pausaDoPrazoUmaAbertaPorChamado() {
        var pausas = new helplixo.web.chamado.PausaRepositorioBanco(sql);
        String numero = "177452";
        assertThat(chamados.porNumero(numero)).isPresent();
        var inicio = java.time.LocalDateTime.of(2026, 11, 26, 9, 0);
        pausas.abrir(new helplixo.web.chamado.Pausa(numero, inicio, null, "Esperando o usuário.", "Diego", null));
        assertThat(pausas.doChamado(numero)).singleElement().matches(helplixo.web.chamado.Pausa::aberta);
        // o índice pausa_aberta_unica recusa a segunda pausa aberta
        assertThatThrownBy(() -> pausas.abrir(new helplixo.web.chamado.Pausa(numero, inicio.plusHours(1), null, "De novo.", "Diego", null)))
                .isInstanceOf(RuntimeException.class);
        pausas.fechar(numero, inicio.plusHours(2), "Rafael");
        assertThat(pausas.doChamado(numero)).singleElement().satisfies(p -> {
            assertThat(p.aberta()).isFalse();
            assertThat(p.quemRetomou()).isEqualTo("Rafael");
        });
    }

    @Test
    void resultadoDoPrazoGravaSubstituiEApaga() {
        var resultados = new helplixo.web.chamado.ResultadoPrazoRepositorioBanco(sql);
        var fechado = java.time.LocalDateTime.of(2026, 11, 26, 9, 55);
        resultados.gravar(new helplixo.web.chamado.ResultadoPrazo("177452", "Urgente", 120, 480, false, fechado));
        resultados.gravar(new helplixo.web.chamado.ResultadoPrazo("177452", "Urgente", 120, 100, true, fechado));
        assertThat(resultados.todos()).filteredOn(r -> r.numero().equals("177452")).singleElement()
                .satisfies(r -> assertThat(r.noPrazo()).isTrue());
        resultados.apagar("177452");
        assertThat(resultados.todos()).extracting(helplixo.web.chamado.ResultadoPrazo::numero).doesNotContain("177452");
    }
}

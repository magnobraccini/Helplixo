package helplixo.web.estoque;

import helplixo.web.Cargos;
import helplixo.web.Limites;
import helplixo.web.RegraVioladaException;
import helplixo.web.banco.Transacao;
import helplixo.web.chamado.Chamado;
import helplixo.web.chamado.ChamadoRepositorio;
import helplixo.web.estoque.Estoque.Deposito;
import helplixo.web.estoque.Estoque.Entrada;
import helplixo.web.estoque.Estoque.Item;
import helplixo.web.estoque.Estoque.Movimento;
import helplixo.web.estoque.Estoque.Saldo;
import helplixo.web.trilha.Evento;
import helplixo.web.trilha.Trilha;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Regras do Estoque (proposta "módulo de controle de estoque"; PROJECAO.md, fase 2, item 7).
 *
 * - O saldo só muda por movimento, e nunca fica negativo. Movimento não se altera: erro se corrige com estorno.
 * - Cada depósito tem um setor dono; só quem é do setor movimenta. Ler é livre para todos.
 * - Cadastro de item, mínimo, entrada, saldo inicial e estorno: modo edição (conferido no controller). Cadastro, mínimo,
 *   entrada e saldo inicial são do Chefe; estorno: o Chefe, ou o Técnico no próprio movimento do mesmo dia.
 * - Saída, perda, devolução e transferência: Técnico e Chefe de TI. A Triagem consulta.
 * - Custo médio ponderado por item e depósito: muda só com entrada de valor (e com o estorno dela); a saída leva o custo da hora.
 * - Uma gravação de estoque por vez (trava do estoque), dentro de uma transação: tudo ou nada.
 */
@Service
public class EstoqueServico {

    static final String CHEFE = "Chefe de TI";
    static final Set<String> MOVIMENTAM = Set.of("Técnico", CHEFE);
    static final int MAXIMO_QUANTIDADE = 1_000_000;
    static final int MAXIMO_LINHAS = 100;
    static final int MAXIMO_PECAS = 20;
    static final int MOVIMENTOS_NA_FICHA = 50;
    private static final String CODIGO = "[A-Z0-9][A-Z0-9-]{1,19}";

    // ---------- o que chega das telas ----------

    public record PedidoItem(String codigo, String nome, String categoria, String unidade, List<String> compativeis, Boolean ativo) {}

    public record PedidoMinimo(String deposito, Integer minimo) {}

    public record Linha(String codigo, Integer quantidade, BigDecimal valorUnitario) {}

    /** origem: "nota" (compra, com nota fiscal e valor) ou "contrato" (reserva do contrato, sem nota nem valor). */
    public record PedidoEntrada(String origem, LocalDate dia, String fornecedor, String notaFiscal, String processo, String contrato,
                                String deposito, List<Linha> itens) {}

    public record PedidoSaldoInicial(String deposito, List<Linha> itens) {}

    /** tipo: "Saída para chamado" (pede o chamado), "Saída" ou "Perda ou avaria" (pedem o motivo). */
    public record PedidoSaida(String tipo, String codigo, String deposito, Integer quantidade, String motivo, String chamado) {}

    public record PedidoDevolucao(String codigo, String deposito, Integer quantidade, String motivo, String chamado) {}

    public record PedidoTransferencia(String codigo, String de, String para, Integer quantidade, String motivo) {}

    public record PedidoEstorno(String motivo) {}

    /** Uma linha de "Peças usadas" do formulário Resultado do chamado. Depósito vazio = o único do setor. */
    public record PedidoPeca(String codigo, String deposito, Integer quantidade) {}

    /** Peça conferida, pronta para a baixa. */
    public record PecaConferida(Item item, Deposito deposito, int quantidade) {}

    /** As peças conferidas do formulário Resultado, e quem baixa. Vazia quando não houve peça. */
    public record BaixaDePecas(List<PecaConferida> pecas, String quem, String cargo) {
        public static final BaixaDePecas NENHUMA = new BaixaDePecas(List.of(), null, null);

        public boolean vazia() {
            return pecas.isEmpty();
        }

        /** A linha do andamento do chamado: "Peças: 1 un. Toner HP 58A (TON-58A), 2 un. ...". */
        public String anotacao() {
            return "Peças: " + pecas.stream().map(p -> p.quantidade() + " " + p.item().unidade() + " " + p.item().nome()
                    + " (" + p.item().codigo() + ")").collect(Collectors.joining(", ")) + ".";
        }
    }

    // ---------- o que volta para as telas ----------

    /** situacao: abaixo (do mínimo), atencao (no mínimo ou até 20% acima), ok, sem-minimo, inativo. */
    public record SaldoVista(String deposito, int quantidade, int minimo, BigDecimal custoMedio, BigDecimal valorTotal, String situacao) {}

    /** Uma linha da lista de itens: a soma dos depósitos e a pior situação entre eles. */
    public record ItemVista(String codigo, String nome, String categoria, String unidade, boolean ativo, List<String> compativeis,
                            int quantidade, int minimo, String situacao) {}

    public record MovimentoVista(long id, LocalDateTime quando, String tipo, String codigo, String item, String unidade, String deposito,
                                 int quantidade, BigDecimal valorUnitario, String outroDeposito, String chamado, String nSemin,
                                 Long estornoDe, boolean estornado, String motivo, String quem, String cargo) {}

    public record Preco(LocalDate dia, String fornecedor, String notaFiscal, int quantidade, BigDecimal valorUnitario) {}

    public record Ficha(Item item, List<SaldoVista> saldos, List<MovimentoVista> movimentos, List<Preco> precos) {}

    public record Aviso(String codigo, String nome, String unidade, String deposito, int quantidade, int minimo) {}

    public record Opcoes(List<String> categorias, List<String> unidades, List<Deposito> depositos, List<String> tiposSaida, List<String> tipos) {}

    public record ResultadoEntrada(long entrada, List<MovimentoVista> movimentos) {}

    private final EstoqueRepositorio repositorio;
    private final ChamadoRepositorio chamados;
    private final Transacao transacao;
    private final Trilha trilha;
    private final Clock relogio;

    public EstoqueServico(EstoqueRepositorio repositorio, ChamadoRepositorio chamados, Transacao transacao, Trilha trilha, Clock relogio) {
        this.repositorio = repositorio;
        this.chamados = chamados;
        this.transacao = transacao;
        this.trilha = trilha;
        this.relogio = relogio;
    }

    // ================= leitura =================

    public Opcoes opcoes() {
        return new Opcoes(Estoque.CATEGORIAS, Estoque.UNIDADES, repositorio.depositos().stream().filter(Deposito::ativo).toList(),
                Estoque.TIPOS_SAIDA, Estoque.TIPOS);
    }

    /** Busca sem acento no código, nome e modelos compatíveis. situacao (opcional) filtra: abaixo, atencao... */
    public List<ItemVista> itens(String q, String categoria, String situacao, boolean comInativos) {
        String termo = q == null ? "" : semAcento(q.trim());
        Map<String, List<Saldo>> porItem = repositorio.saldos().stream().collect(Collectors.groupingBy(Saldo::codigo));
        return repositorio.itens().stream()
                .filter(i -> comInativos || i.ativo())
                .filter(i -> categoria == null || categoria.isBlank() || i.categoria().equals(categoria))
                .filter(i -> termo.isEmpty() || semAcento(i.codigo() + " " + i.nome() + " " + String.join(" ", i.compativeis())).contains(termo))
                .map(i -> vista(i, porItem.getOrDefault(i.codigo(), List.of())))
                .filter(v -> situacao == null || situacao.isBlank() || v.situacao().equals(situacao))
                .toList();
    }

    public Ficha ficha(String codigo) {
        Item item = itemExistente(codigo);
        List<SaldoVista> saldos = repositorio.saldos().stream().filter(s -> s.codigo().equals(item.codigo()))
                .sorted(Comparator.comparing(Saldo::deposito)).map(s -> saldoVista(item, s)).toList();
        List<MovimentoVista> movimentos = vistas(repositorio.movimentosDoItem(item.codigo(), MOVIMENTOS_NA_FICHA));
        List<Preco> precos = repositorio.entradasComValor(item.codigo()).stream().map(m -> {
            Optional<Entrada> e = m.entradaId() == null ? Optional.empty() : repositorio.entrada(m.entradaId());
            return new Preco(e.map(Entrada::dia).orElse(m.quando().toLocalDate()), e.map(Entrada::fornecedor).orElse(m.tipo()),
                    e.map(Entrada::notaFiscal).orElse(null), m.quantidade(), m.valorUnitario());
        }).toList();
        return new Ficha(item, saldos, movimentos, precos);
    }

    /** Movimentos do período (sem datas: últimos 30 dias), com filtros de tipo, chamado e busca no item. */
    public List<MovimentoVista> movimentos(LocalDate de, LocalDate ate, String tipo, String chamado, String q) {
        LocalDate fim = ate == null ? LocalDate.now(relogio) : ate;
        LocalDate inicio = de == null ? fim.minusDays(30) : de;
        if (inicio.isAfter(fim)) throw new RegraVioladaException(List.of("A data inicial é depois da final."));
        String termo = q == null ? "" : semAcento(q.trim());
        return vistas(repositorio.movimentos(inicio.atStartOfDay(), fim.plusDays(1).atStartOfDay())).stream()
                .filter(m -> tipo == null || tipo.isBlank() || m.tipo().equals(tipo))
                .filter(m -> chamado == null || chamado.isBlank() || chamado.trim().equals(m.chamado()))
                .filter(m -> termo.isEmpty() || semAcento(m.codigo() + " " + m.item() + " " + m.quem() + " " + Objects.toString(m.motivo(), "")
                        + " " + Objects.toString(m.nSemin(), "")).contains(termo))
                .toList();
    }

    /** Itens ativos abaixo do mínimo (sino e Início). cargo: só os depósitos do setor dele; sem cargo, todos. */
    public List<Aviso> avisos(String cargo) {
        String setor = Cargos.setorDe(cargo);
        Set<String> doSetor = repositorio.depositos().stream().filter(d -> setor == null || d.setor().equals(setor)).map(Deposito::nome)
                .collect(Collectors.toSet());
        Map<String, Item> itens = repositorio.itens().stream().collect(Collectors.toMap(Item::codigo, Function.identity()));
        return repositorio.saldos().stream()
                .filter(s -> doSetor.contains(s.deposito()) && s.minimo() > 0 && s.quantidade() < s.minimo())
                .filter(s -> itens.containsKey(s.codigo()) && itens.get(s.codigo()).ativo())
                .map(s -> {
                    Item i = itens.get(s.codigo());
                    return new Aviso(i.codigo(), i.nome(), i.unidade(), s.deposito(), s.quantidade(), s.minimo());
                })
                .sorted(Comparator.comparing(Aviso::nome, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    // ================= catálogo =================

    public Item cadastrar(PedidoItem p, String usuario, String cargo) {
        String quem = exigirChefe(usuario, cargo, "cadastra itens");
        String codigo = p == null || p.codigo() == null ? "" : p.codigo().trim().toUpperCase();
        List<String> erros = new ArrayList<>();
        if (!codigo.matches(CODIGO)) {
            erros.add("O código tem de 2 a 20 letras, números ou traços, começando por letra ou número (ex.: TON-58A).");
        }
        DadosItem d = conferirDados(p, erros, codigo);
        if (repositorio.item(codigo).isPresent()) erros.add("Já existe um item com o código " + codigo + ".");
        if (!erros.isEmpty()) throw new RegraVioladaException(erros);
        Item novo = new Item(codigo, d.nome(), d.categoria(), d.unidade(), d.compativeis(), true, agora(), quem);
        transacao.executar(() -> repositorio.comTrava(() -> {
            repositorio.salvar(novo);
            return null;
        }));
        trilha.registrar(quem, cargo, Evento.ESTOQUE, "cadastrou item", codigo, novo.nome() + " (" + novo.categoria() + ", " + novo.unidade() + ")");
        return novo;
    }

    public Item editar(String codigoItem, PedidoItem p, String usuario, String cargo) {
        String quem = exigirChefe(usuario, cargo, "edita itens");
        Item atual = itemExistente(codigoItem);
        List<String> erros = new ArrayList<>();
        DadosItem d = conferirDados(p, erros, atual.codigo());
        boolean ativo = p == null || p.ativo() == null ? atual.ativo() : p.ativo();
        if (!ativo && atual.ativo()) {
            int total = repositorio.saldos().stream().filter(s -> s.codigo().equals(atual.codigo())).mapToInt(Saldo::quantidade).sum();
            if (total > 0) erros.add("O item ainda tem " + total + " " + atual.unidade() + " em estoque: dê saída antes de desativar.");
        }
        if (!erros.isEmpty()) throw new RegraVioladaException(erros);
        Item novo = atual.com(d.nome(), d.categoria(), d.unidade(), d.compativeis(), ativo);
        String mudou = Trilha.juntar(Trilha.mudou("nome", atual.nome(), novo.nome()), Trilha.mudou("categoria", atual.categoria(), novo.categoria()),
                Trilha.mudou("unidade", atual.unidade(), novo.unidade()),
                Trilha.mudou("compatível com", String.join(", ", atual.compativeis()), String.join(", ", novo.compativeis())),
                Trilha.mudou("ativo", atual.ativo(), novo.ativo()));
        if (mudou == null) return atual;
        transacao.executar(() -> repositorio.comTrava(() -> {
            repositorio.salvar(novo);
            return null;
        }));
        trilha.registrar(quem, cargo, Evento.ESTOQUE, "editou item", novo.codigo(), mudou);
        return novo;
    }

    public SaldoVista definirMinimo(String codigoItem, PedidoMinimo p, String usuario, String cargo) {
        String quem = exigirChefe(usuario, cargo, "define o estoque mínimo");
        Item item = itemExistente(codigoItem);
        Deposito deposito = depositoDoSetor(p == null ? null : p.deposito(), cargo);
        Integer minimo = p == null ? null : p.minimo();
        if (minimo == null || minimo < 0 || minimo > MAXIMO_QUANTIDADE) {
            throw new RegraVioladaException(List.of("O mínimo é um número inteiro de 0 a " + MAXIMO_QUANTIDADE + "."));
        }
        Saldo novo = transacao.executar(() -> repositorio.comTrava(() -> {
            Saldo atual = repositorio.saldo(item.codigo(), deposito.nome()).orElse(Saldo.vazio(item.codigo(), deposito.nome()));
            Saldo s = atual.comMinimo(minimo);
            repositorio.salvarMinimo(s);
            trilha.registrar(quem, cargo, Evento.ESTOQUE, "mudou o mínimo", item.codigo(),
                    Trilha.mudou("mínimo em " + deposito.nome(), atual.minimo(), minimo));
            return s;
        }));
        return saldoVista(item, novo);
    }

    // ================= movimentos =================

    public ResultadoEntrada registrarEntrada(PedidoEntrada p, String usuario, String cargo) {
        String quem = exigirChefe(usuario, cargo, "registra entradas");
        if (p == null) throw new RegraVioladaException(List.of("Preencha a entrada."));
        List<String> erros = new ArrayList<>();
        boolean contrato = "contrato".equals(p.origem());
        if (!contrato && !"nota".equals(p.origem())) erros.add("Escolha a origem: nota (compra) ou contrato.");
        if (p.dia() == null) erros.add("Informe o dia da entrada.");
        else if (p.dia().isAfter(LocalDate.now(relogio))) erros.add("O dia da entrada não pode estar no futuro.");
        String fornecedor = texto(p.fornecedor());
        if (fornecedor == null) erros.add("Informe o fornecedor.");
        Limites.conferir(erros, fornecedor, Limites.CURTO, "O fornecedor");
        String nota = texto(p.notaFiscal()), processo = texto(p.processo()), numeroContrato = texto(p.contrato());
        if (!contrato && nota == null) erros.add("Informe o número da nota fiscal.");
        if (contrato && numeroContrato == null) erros.add("Informe o contrato.");
        Limites.conferir(erros, nota, Limites.CURTO, "A nota fiscal");
        Limites.conferir(erros, processo, Limites.CURTO, "O processo");
        Limites.conferir(erros, numeroContrato, Limites.CURTO, "O contrato");
        Deposito deposito = depositoDoSetor(p.deposito(), cargo);
        List<Linha> linhas = conferirLinhas(p.itens(), !contrato, contrato, erros);
        if (!erros.isEmpty()) throw new RegraVioladaException(erros);
        LocalDateTime quando = agora();
        String tipo = contrato ? Estoque.ENTRADA_CONTRATO : Estoque.ENTRADA;
        return transacao.executar(() -> repositorio.comTrava(() -> {
            long id = repositorio.guardar(new Entrada(0, p.dia(), contrato ? "contrato" : "nota", fornecedor, nota, processo, numeroContrato, quem, quando));
            List<Movimento> feitos = new ArrayList<>();
            for (Linha l : linhas) {
                Saldo atual = saldoAtual(l.codigo(), deposito.nome());
                BigDecimal custo = contrato ? atual.custoMedio() : media(atual, l.quantidade(), l.valorUnitario());
                feitos.add(repositorio.registrar(new Movimento(0, quando, tipo, l.codigo(), deposito.nome(), l.quantidade(),
                        contrato ? null : l.valorUnitario(), id, null, null, null, null, null, quem, cargo),
                        atual.com(atual.quantidade() + l.quantidade(), custo)));
            }
            return new ResultadoEntrada(id, vistas(feitos));
        }));
    }

    /** A cópia do sistema atual: cada item só recebe saldo inicial uma vez por depósito, e antes de qualquer outro movimento. */
    public List<MovimentoVista> registrarSaldoInicial(PedidoSaldoInicial p, String usuario, String cargo) {
        String quem = exigirChefe(usuario, cargo, "registra o saldo inicial");
        List<String> erros = new ArrayList<>();
        Deposito deposito = depositoDoSetor(p == null ? null : p.deposito(), cargo);
        List<Linha> linhas = conferirLinhas(p == null ? null : p.itens(), false, false, erros);
        if (!erros.isEmpty()) throw new RegraVioladaException(erros);
        LocalDateTime quando = agora();
        return transacao.executar(() -> repositorio.comTrava(() -> {
            List<String> jaTem = linhas.stream().map(Linha::codigo)
                    .filter(c -> repositorio.movimentosDoItem(c, Integer.MAX_VALUE).stream().anyMatch(m -> m.deposito().equals(deposito.nome())))
                    .toList();
            if (!jaTem.isEmpty()) {
                throw new RegraVioladaException(List.of("Estes itens já têm movimentos em " + deposito.nome() + ": " + String.join(", ", jaTem) + "."));
            }
            List<Movimento> feitos = new ArrayList<>();
            for (Linha l : linhas) {
                Saldo atual = saldoAtual(l.codigo(), deposito.nome());
                BigDecimal valor = l.valorUnitario() == null ? BigDecimal.ZERO : escala(l.valorUnitario());
                feitos.add(repositorio.registrar(new Movimento(0, quando, Estoque.SALDO_INICIAL, l.codigo(), deposito.nome(), l.quantidade(),
                        l.valorUnitario() == null ? null : valor, null, null, null, null, null, "Cópia do sistema atual", quem, cargo),
                        atual.com(l.quantidade(), valor)));
            }
            return vistas(feitos);
        }));
    }

    public MovimentoVista darSaida(PedidoSaida p, String usuario, String cargo) {
        String quem = exigirQuemMovimenta(usuario, cargo);
        if (p == null) throw new RegraVioladaException(List.of("Preencha a saída."));
        List<String> erros = new ArrayList<>();
        String tipo = p.tipo() == null || p.tipo().isBlank() ? null : p.tipo().trim();
        if (tipo == null || !Estoque.TIPOS_SAIDA.contains(tipo)) erros.add("Escolha o tipo: " + String.join(", ", Estoque.TIPOS_SAIDA) + ".");
        Item item = itemAtivo(p.codigo(), erros);
        Deposito deposito = depositoDoSetor(p.deposito(), cargo);
        int quantidade = quantidade(p.quantidade(), erros);
        String motivo = texto(p.motivo());
        Limites.conferir(erros, motivo, Limites.CURTO, "O motivo");
        Chamado chamado = null;
        if (Estoque.SAIDA_CHAMADO.equals(tipo)) {
            chamado = chamadoExistente(p.chamado(), erros);
        } else if (tipo != null && Estoque.TIPOS_SAIDA.contains(tipo)) {
            if (motivo == null) erros.add("Escreva o motivo da " + tipo.toLowerCase() + ".");
            if (texto(p.chamado()) != null) erros.add("Para ligar a um chamado, use o tipo " + Estoque.SAIDA_CHAMADO + ".");
        }
        if (!erros.isEmpty()) throw new RegraVioladaException(erros);
        Chamado doChamado = chamado;
        return gravarComChamado(doChamado == null ? null : doChamado.numero(), () -> {
            Saldo atual = saldoAtual(item.codigo(), deposito.nome());
            if (atual.quantidade() < quantidade) throw semSaldo(item, deposito, atual);
            Movimento m = repositorio.registrar(new Movimento(0, agora(), tipo, item.codigo(), deposito.nome(), -quantidade, atual.custoMedio(),
                    null, null, doChamado == null ? null : doChamado.numero(), doChamado == null || doChamado.semMaquina() ? null : doChamado.nSemin(),
                    null, motivo, quem, cargo), atual.com(atual.quantidade() - quantidade, atual.custoMedio()));
            if (doChamado != null) anotarNoChamado(doChamado.numero(), "Peças: " + quantidade + " " + item.unidade() + " " + item.nome()
                    + " (" + item.codigo() + ").", quem);
            return vista(m);
        });
    }

    /** A peça volta ao depósito (retirada de uma máquina e ainda boa, ou pegou a mais). Entra pelo custo médio atual. */
    public MovimentoVista devolver(PedidoDevolucao p, String usuario, String cargo) {
        String quem = exigirQuemMovimenta(usuario, cargo);
        if (p == null) throw new RegraVioladaException(List.of("Preencha a devolução."));
        List<String> erros = new ArrayList<>();
        Item item = itemAtivo(p.codigo(), erros);
        Deposito deposito = depositoDoSetor(p.deposito(), cargo);
        int quantidade = quantidade(p.quantidade(), erros);
        String motivo = texto(p.motivo());
        if (motivo == null) erros.add("Escreva o motivo da devolução (ex.: peça retirada do IC21, ainda boa).");
        Limites.conferir(erros, motivo, Limites.CURTO, "O motivo");
        Chamado chamado = texto(p.chamado()) == null ? null : chamadoExistente(p.chamado(), erros);
        if (!erros.isEmpty()) throw new RegraVioladaException(erros);
        return gravarComChamado(chamado == null ? null : chamado.numero(), () -> {
            Saldo atual = saldoAtual(item.codigo(), deposito.nome());
            Movimento m = repositorio.registrar(new Movimento(0, agora(), Estoque.DEVOLUCAO, item.codigo(), deposito.nome(), quantidade,
                    atual.custoMedio(), null, null, chamado == null ? null : chamado.numero(),
                    chamado == null || chamado.semMaquina() ? null : chamado.nSemin(), null, motivo, quem, cargo),
                    atual.com(atual.quantidade() + quantidade, atual.custoMedio()));
            if (chamado != null) anotarNoChamado(chamado.numero(), "Peça devolvida ao estoque: " + quantidade + " " + item.unidade() + " "
                    + item.nome() + " (" + item.codigo() + ").", quem);
            return vista(m);
        });
    }

    /** Entre depósitos do mesmo setor. Dois movimentos: − na origem e + no destino, com o custo médio da origem. */
    public List<MovimentoVista> transferir(PedidoTransferencia p, String usuario, String cargo) {
        String quem = exigirQuemMovimenta(usuario, cargo);
        if (p == null) throw new RegraVioladaException(List.of("Preencha a transferência."));
        List<String> erros = new ArrayList<>();
        Item item = itemAtivo(p.codigo(), erros);
        int quantidade = quantidade(p.quantidade(), erros);
        String motivo = texto(p.motivo());
        Limites.conferir(erros, motivo, Limites.CURTO, "O motivo");
        if (p.de() == null || p.para() == null || p.de().isBlank() || p.para().isBlank()) erros.add("Escolha os dois depósitos.");
        if (!erros.isEmpty()) throw new RegraVioladaException(erros);
        Deposito de = depositoDoSetor(p.de(), cargo), para = depositoDoSetor(p.para(), cargo);
        if (de.nome().equals(para.nome())) throw new RegraVioladaException(List.of("O destino precisa ser outro depósito."));
        return transacao.executar(() -> repositorio.comTrava(() -> {
            Saldo origem = saldoAtual(item.codigo(), de.nome());
            if (origem.quantidade() < quantidade) throw semSaldo(item, de, origem);
            Saldo destino = saldoAtual(item.codigo(), para.nome());
            LocalDateTime quando = agora();
            Movimento sai = repositorio.registrar(new Movimento(0, quando, Estoque.TRANSFERENCIA, item.codigo(), de.nome(), -quantidade,
                    origem.custoMedio(), null, para.nome(), null, null, null, motivo, quem, cargo),
                    origem.com(origem.quantidade() - quantidade, origem.custoMedio()));
            Movimento entra = repositorio.registrar(new Movimento(0, quando, Estoque.TRANSFERENCIA, item.codigo(), para.nome(), quantidade,
                    origem.custoMedio(), null, de.nome(), null, null, null, motivo, quem, cargo),
                    destino.com(destino.quantidade() + quantidade, media(destino, quantidade, origem.custoMedio())));
            return vistas(List.of(sai, entra));
        }));
    }

    /**
     * Desfaz um movimento com outro, de sinal contrário (o original fica como estava, marcado "estornado").
     * Não vale para estorno, transferência (faça a transferência de volta) nem para o que já foi estornado.
     */
    public MovimentoVista estornar(long id, PedidoEstorno p, String usuario, String cargo) {
        String quem = conferirQuem(usuario, cargo);
        String motivo = p == null ? null : texto(p.motivo());
        List<String> erros = new ArrayList<>();
        if (motivo == null) erros.add("Escreva o motivo do estorno.");
        Limites.conferir(erros, motivo, Limites.CURTO, "O motivo");
        if (!erros.isEmpty()) throw new RegraVioladaException(erros);
        // o movimento não muda: o chamado dele pode ser lido antes das travas
        String chamadoDoOriginal = repositorio.movimento(id).map(Movimento::chamado).orElse(null);
        return gravarComChamado(chamadoDoOriginal, () -> {
            Movimento original = repositorio.movimento(id)
                    .orElseThrow(() -> new RegraVioladaException(List.of("Não encontrei o movimento " + id + ".")));
            if (!CHEFE.equals(cargo)) {
                boolean proprio = quem.equalsIgnoreCase(original.quem()) && original.quando().toLocalDate().equals(LocalDate.now(relogio));
                if (!MOVIMENTAM.contains(cargo) || !proprio) {
                    throw new RegraVioladaException(List.of("Só o Chefe de TI estorna este movimento. O Técnico estorna só o que ele mesmo registrou hoje."));
                }
            }
            if (original.tipo().equals(Estoque.ESTORNO)) throw new RegraVioladaException(List.of("Um estorno não pode ser estornado."));
            if (original.tipo().equals(Estoque.TRANSFERENCIA)) {
                throw new RegraVioladaException(List.of("Transferência não se estorna: faça a transferência de volta."));
            }
            if (repositorio.estornoDe(id).isPresent()) throw new RegraVioladaException(List.of("Este movimento já foi estornado."));
            Deposito deposito = depositoDoSetor(original.deposito(), cargo);
            Item item = itemExistente(original.codigo());
            Saldo atual = saldoAtual(original.codigo(), original.deposito());
            int nova = atual.quantidade() - original.quantidade();
            if (nova < 0) {
                throw new RegraVioladaException(List.of("Não dá para estornar: o saldo de " + item.nome() + " em " + deposito.nome() + " ficaria negativo (tem "
                        + atual.quantidade() + " " + item.unidade() + " agora). Parte do que entrou já saiu."));
            }
            BigDecimal custo = atual.custoMedio();
            boolean entradaComValor = original.quantidade() > 0 && original.valorUnitario() != null
                    && (original.tipo().equals(Estoque.ENTRADA) || original.tipo().equals(Estoque.SALDO_INICIAL));
            if (entradaComValor && nova > 0) {
                BigDecimal total = atual.custoMedio().multiply(BigDecimal.valueOf(atual.quantidade()))
                        .subtract(original.valorUnitario().multiply(BigDecimal.valueOf(original.quantidade())));
                if (total.signum() >= 0) custo = escala(total.divide(BigDecimal.valueOf(nova), 4, RoundingMode.HALF_UP));
            }
            Movimento m = repositorio.registrar(new Movimento(0, agora(), Estoque.ESTORNO, original.codigo(), original.deposito(), -original.quantidade(),
                    original.valorUnitario(), original.entradaId(), null, original.chamado(), original.nSemin(), original.id(), motivo, quem, cargo),
                    atual.com(nova, custo));
            if (original.chamado() != null) anotarNoChamado(original.chamado(), "Estorno de peça (" + original.tipo().toLowerCase() + "): "
                    + Math.abs(original.quantidade()) + " " + item.unidade() + " " + item.nome() + ". Motivo: " + motivo, quem);
            trilha.registrar(quem, cargo, Evento.ESTOQUE, "estornou movimento", "movimento " + original.id(),
                    original.tipo() + " de " + original.quantidade() + " " + item.unidade() + " " + item.codigo() + " em " + original.deposito() + ". Motivo: " + motivo);
            return vista(m);
        });
    }

    // ================= peças usadas no chamado =================

    /**
     * Confere as "Peças usadas" do formulário Resultado sem gravar nada; os erros entram na lista do formulário.
     * O saldo é conferido aqui para o aviso sair junto com os outros, e de novo na baixa, já com a trava.
     */
    public BaixaDePecas conferirPecas(List<PedidoPeca> pedido, String usuario, String cargo, List<String> erros) {
        List<PedidoPeca> linhas = pedido == null ? List.of() : pedido.stream().filter(Objects::nonNull).toList();
        if (linhas.isEmpty()) return BaixaDePecas.NENHUMA;
        if (!Cargos.existe(cargo) || usuario == null || usuario.isBlank()) {
            erros.add("Informe quem está fazendo (nome e cargo) para dar baixa nas peças.");
            return BaixaDePecas.NENHUMA;
        }
        if (!MOVIMENTAM.contains(cargo)) {
            erros.add("O perfil " + cargo + " não dá baixa em peças: só Técnico e Chefe de TI.");
            return BaixaDePecas.NENHUMA;
        }
        if (linhas.size() > MAXIMO_PECAS) {
            erros.add("No máximo " + MAXIMO_PECAS + " peças por registro.");
            return BaixaDePecas.NENHUMA;
        }
        List<PecaConferida> certas = new ArrayList<>();
        Map<String, Integer> somadas = new java.util.LinkedHashMap<>();
        for (PedidoPeca l : linhas) {
            List<String> daLinha = new ArrayList<>();
            Item item = itemAtivo(l.codigo(), daLinha);
            int quantidade = quantidade(l.quantidade(), daLinha);
            Deposito deposito = null;
            try {
                deposito = depositoDoSetor(l.deposito(), cargo);
            } catch (RegraVioladaException e) {
                daLinha.addAll(e.erros());
            }
            if (!daLinha.isEmpty()) {
                String rotulo = item.codigo().isEmpty() ? "sem código" : item.codigo();
                daLinha.forEach(e -> erros.add("Peça " + rotulo + ": " + minuscula(e)));
                continue;
            }
            certas.add(new PecaConferida(item, deposito, quantidade));
            somadas.merge(item.codigo() + "|" + deposito.nome(), quantidade, Integer::sum);
        }
        for (PecaConferida p : certas) {
            String chave = p.item().codigo() + "|" + p.deposito().nome();
            Integer total = somadas.remove(chave);
            if (total == null) continue;
            Saldo atual = saldoAtual(p.item().codigo(), p.deposito().nome());
            if (atual.quantidade() < total) erros.add(semSaldo(p.item(), p.deposito(), atual).erros().get(0));
        }
        return new BaixaDePecas(certas, usuario.trim(), cargo);
    }

    /**
     * Dá baixa nas peças ("Saída para chamado"). Chamada pelo formulário Resultado dentro da transação dele e com a trava
     * do chamado já pega: aqui entra a trava do estoque. Sem saldo, lança o erro e o banco desfaz o chamado também.
     */
    public void baixarPecas(BaixaDePecas baixa, Chamado chamado) {
        if (baixa.vazia()) return;
        repositorio.comTrava(() -> {
            Map<String, Saldo> saldos = new java.util.HashMap<>();
            for (PecaConferida p : baixa.pecas()) {
                String chave = p.item().codigo() + "|" + p.deposito().nome();
                Saldo atual = saldos.computeIfAbsent(chave, k -> saldoAtual(p.item().codigo(), p.deposito().nome()));
                if (atual.quantidade() < p.quantidade()) throw semSaldo(p.item(), p.deposito(), atual);
                saldos.put(chave, atual.com(atual.quantidade() - p.quantidade(), atual.custoMedio()));
            }
            for (PecaConferida p : baixa.pecas()) {
                Saldo atual = saldoAtual(p.item().codigo(), p.deposito().nome());
                repositorio.registrar(new Movimento(0, agora(), Estoque.SAIDA_CHAMADO, p.item().codigo(), p.deposito().nome(), -p.quantidade(),
                        atual.custoMedio(), null, null, chamado.numero(), chamado.semMaquina() ? null : chamado.nSemin(), null, null,
                        baixa.quem(), baixa.cargo()), atual.com(atual.quantidade() - p.quantidade(), atual.custoMedio()));
            }
            return null;
        });
    }

    private static String minuscula(String frase) {
        return frase.isEmpty() ? frase : Character.toLowerCase(frase.charAt(0)) + frase.substring(1);
    }

    // ================= conferências =================

    private record DadosItem(String nome, String categoria, String unidade, List<String> compativeis) {}

    private DadosItem conferirDados(PedidoItem p, List<String> erros, String codigo) {
        String nome = p == null ? null : texto(p.nome());
        if (nome == null) erros.add("Escreva o nome do item.");
        Limites.conferir(erros, nome, Limites.CURTO, "O nome");
        if (nome != null) {
            repositorio.itens().stream().filter(i -> i.nome().equalsIgnoreCase(nome) && !i.codigo().equals(codigo)).findFirst()
                    .ifPresent(i -> erros.add("Já existe o item " + i.nome() + " (" + i.codigo() + ")."));
        }
        String categoria = p == null ? null : p.categoria();
        if (categoria == null || !Estoque.CATEGORIAS.contains(categoria)) erros.add("Escolha a categoria: " + String.join(", ", Estoque.CATEGORIAS) + ".");
        String unidade = p == null ? null : p.unidade();
        if (unidade == null || !Estoque.UNIDADES.contains(unidade)) erros.add("Escolha a unidade: " + String.join(", ", Estoque.UNIDADES) + ".");
        Set<String> compativeis = new LinkedHashSet<>();
        if (p != null && p.compativeis() != null) {
            for (String m : p.compativeis()) {
                String modelo = texto(m);
                if (modelo == null) continue;
                Limites.conferir(erros, modelo, Limites.CURTO, "O modelo compatível");
                if (compativeis.stream().noneMatch(modelo::equalsIgnoreCase)) compativeis.add(modelo);
            }
        }
        if (compativeis.size() > 50) erros.add("No máximo 50 modelos compatíveis.");
        return new DadosItem(nome, categoria, unidade, List.copyOf(compativeis));
    }

    /** Linhas de entrada ou saldo inicial: item ativo, sem repetir, quantidade positiva; valor obrigatório na nota, proibido no contrato. */
    private List<Linha> conferirLinhas(List<Linha> linhas, boolean exigeValor, boolean semValor, List<String> erros) {
        if (linhas == null || linhas.isEmpty()) {
            erros.add("Inclua pelo menos um item.");
            return List.of();
        }
        if (linhas.size() > MAXIMO_LINHAS) erros.add("No máximo " + MAXIMO_LINHAS + " itens por vez.");
        List<Linha> certas = new ArrayList<>();
        Set<String> vistos = new HashSet<>();
        int n = 0;
        for (Linha l : linhas) {
            n++;
            String codigo = l == null || l.codigo() == null ? "" : l.codigo().trim().toUpperCase();
            List<String> daLinha = new ArrayList<>();
            Optional<Item> item = repositorio.item(codigo);
            if (item.isEmpty()) daLinha.add("Linha " + n + ": não encontrei o item " + (codigo.isEmpty() ? "(vazio)" : codigo) + ".");
            else if (!item.get().ativo()) daLinha.add("Linha " + n + ": o item " + codigo + " está desativado.");
            if (!codigo.isEmpty() && !vistos.add(codigo)) daLinha.add("Linha " + n + ": o item " + codigo + " está repetido; junte as quantidades.");
            Integer q = l == null ? null : l.quantidade();
            if (q == null || q <= 0 || q > MAXIMO_QUANTIDADE) daLinha.add("Linha " + n + ": a quantidade é um número inteiro de 1 a " + MAXIMO_QUANTIDADE + ".");
            BigDecimal valor = l == null ? null : l.valorUnitario();
            if (exigeValor && (valor == null || valor.signum() <= 0)) daLinha.add("Linha " + n + ": informe o valor unitário (maior que zero).");
            if (semValor && valor != null) daLinha.add("Linha " + n + ": entrada por contrato não tem valor unitário.");
            if (valor != null && (valor.signum() < 0 || valor.compareTo(new BigDecimal("10000000")) >= 0)) {
                daLinha.add("Linha " + n + ": o valor unitário precisa estar entre 0 e 9.999.999,99.");
            }
            if (valor != null && valor.scale() > 4) daLinha.add("Linha " + n + ": o valor unitário tem casas decimais demais.");
            erros.addAll(daLinha);
            if (daLinha.isEmpty()) certas.add(new Linha(codigo, q, valor == null ? null : escala(valor)));
        }
        return certas;
    }

    private String exigirChefe(String usuario, String cargo, String acao) {
        String quem = conferirQuem(usuario, cargo);
        if (!CHEFE.equals(cargo)) throw new RegraVioladaException(List.of("O perfil " + cargo + " não " + acao + ": só o Chefe de TI."));
        return quem;
    }

    private String exigirQuemMovimenta(String usuario, String cargo) {
        String quem = conferirQuem(usuario, cargo);
        if (!MOVIMENTAM.contains(cargo)) {
            throw new RegraVioladaException(List.of("O perfil " + cargo + " não movimenta o estoque: só Técnico e Chefe de TI."));
        }
        return quem;
    }

    private static String conferirQuem(String usuario, String cargo) {
        if (!Cargos.existe(cargo) || usuario == null || usuario.isBlank()) {
            throw new RegraVioladaException(List.of("Informe quem está fazendo (nome e cargo)."));
        }
        return usuario.trim();
    }

    /** O depósito pedido (ou, se veio vazio e o setor só tem um, esse), ativo e do setor de quem pede. */
    private Deposito depositoDoSetor(String nome, String cargo) {
        String setor = Cargos.setorDe(cargo);
        List<Deposito> doSetor = repositorio.depositos().stream().filter(d -> d.ativo() && d.setor().equals(setor)).toList();
        if (nome == null || nome.isBlank()) {
            if (doSetor.size() == 1) return doSetor.get(0);
            throw new RegraVioladaException(List.of("Escolha o depósito."));
        }
        Deposito d = repositorio.depositos().stream().filter(x -> x.nome().equalsIgnoreCase(nome.trim())).findFirst()
                .orElseThrow(() -> new RegraVioladaException(List.of("Não encontrei o depósito " + nome.trim() + ".")));
        if (!d.ativo()) throw new RegraVioladaException(List.of("O depósito " + d.nome() + " está desativado."));
        if (!d.setor().equals(setor)) {
            throw new RegraVioladaException(List.of("O depósito " + d.nome() + " é do setor " + d.setor() + ": só quem é de lá movimenta."));
        }
        return d;
    }

    private Item itemExistente(String codigo) {
        String c = codigo == null ? "" : codigo.trim().toUpperCase();
        return repositorio.item(c).orElseThrow(() -> new ItemNaoEncontrado(c));
    }

    private Item itemAtivo(String codigo, List<String> erros) {
        String c = codigo == null ? "" : codigo.trim().toUpperCase();
        Optional<Item> item = repositorio.item(c);
        if (item.isEmpty()) {
            erros.add("Não encontrei o item " + (c.isEmpty() ? "(vazio)" : c) + ".");
            return new Item(c, c, "", "un.", List.of(), false, null, null);
        }
        if (!item.get().ativo()) erros.add("O item " + c + " está desativado.");
        return item.get();
    }

    private Chamado chamadoExistente(String numero, List<String> erros) {
        String n = texto(numero);
        if (n == null) {
            erros.add("Informe o número do chamado.");
            return null;
        }
        Optional<Chamado> c = chamados.porNumero(n);
        if (c.isEmpty()) erros.add("Não encontrei o chamado " + n + ".");
        return c.orElse(null);
    }

    /** Chamada só dentro de gravarComChamado, que já tem a trava do chamado. */
    private void anotarNoChamado(String numero, String texto, String quem) {
        chamados.porNumero(numero).ifPresent(c -> chamados.salvar(c.comAnotacao(new Chamado.Anotacao(texto, agora().withSecond(0), quem))));
    }

    /**
     * Grava dentro da transação e da trava do estoque. Se mexe num chamado, pega antes a trava dele:
     * a ordem é sempre chamado e depois estoque (a mesma do formulário Resultado), para duas gravações nunca esperarem uma pela outra.
     */
    private <T> T gravarComChamado(String numero, Supplier<T> acao) {
        Supplier<T> noEstoque = () -> transacao.executar(() -> repositorio.comTrava(acao));
        return numero == null ? noEstoque.get() : chamados.comTrava(numero, noEstoque);
    }

    private static int quantidade(Integer q, List<String> erros) {
        if (q == null || q <= 0 || q > MAXIMO_QUANTIDADE) {
            erros.add("A quantidade é um número inteiro de 1 a " + MAXIMO_QUANTIDADE + ".");
            return 0;
        }
        return q;
    }

    private static RegraVioladaException semSaldo(Item item, Deposito deposito, Saldo atual) {
        return new RegraVioladaException(List.of(ponto("Não há saldo suficiente de " + item.nome() + " em " + deposito.nome() + ": tem "
                + atual.quantidade() + " " + item.unidade())));
    }

    /** Fecha a frase com ponto, sem dobrar o da unidade ("un."). */
    private static String ponto(String frase) {
        return frase.endsWith(".") ? frase : frase + ".";
    }

    private Saldo saldoAtual(String codigo, String deposito) {
        return repositorio.saldo(codigo, deposito).orElse(Saldo.vazio(codigo, deposito));
    }

    /** Custo médio ponderado depois de entrar "quantidade" pelo valor "valor". */
    static BigDecimal media(Saldo atual, int quantidade, BigDecimal valor) {
        int total = atual.quantidade() + quantidade;
        if (total <= 0) return escala(valor);
        BigDecimal soma = atual.custoMedio().multiply(BigDecimal.valueOf(atual.quantidade())).add(valor.multiply(BigDecimal.valueOf(quantidade)));
        return escala(soma.divide(BigDecimal.valueOf(total), 4, RoundingMode.HALF_UP));
    }

    private static BigDecimal escala(BigDecimal v) {
        return v.setScale(4, RoundingMode.HALF_UP);
    }

    // ================= vistas =================

    private ItemVista vista(Item i, List<Saldo> saldos) {
        int quantidade = saldos.stream().mapToInt(Saldo::quantidade).sum();
        int minimo = saldos.stream().mapToInt(Saldo::minimo).sum();
        String situacao = saldos.stream().map(s -> situacao(i, s)).min(Comparator.comparingInt(EstoqueServico::gravidade))
                .orElse(i.ativo() ? "sem-minimo" : "inativo");
        return new ItemVista(i.codigo(), i.nome(), i.categoria(), i.unidade(), i.ativo(), i.compativeis(), quantidade, minimo, situacao);
    }

    private static SaldoVista saldoVista(Item i, Saldo s) {
        BigDecimal total = s.custoMedio().multiply(BigDecimal.valueOf(s.quantidade())).setScale(2, RoundingMode.HALF_UP);
        return new SaldoVista(s.deposito(), s.quantidade(), s.minimo(), s.custoMedio().setScale(2, RoundingMode.HALF_UP), total, situacao(i, s));
    }

    static String situacao(Item i, Saldo s) {
        if (!i.ativo()) return "inativo";
        if (s.minimo() <= 0) return "sem-minimo";
        if (s.quantidade() < s.minimo()) return "abaixo";
        if (s.quantidade() <= Math.ceil(s.minimo() * 1.2)) return "atencao";
        return "ok";
    }

    private static int gravidade(String situacao) {
        return switch (situacao) {
            case "abaixo" -> 0;
            case "atencao" -> 1;
            case "ok" -> 2;
            case "sem-minimo" -> 3;
            default -> 4;
        };
    }

    private MovimentoVista vista(Movimento m) {
        return vistas(List.of(m)).get(0);
    }

    private List<MovimentoVista> vistas(List<Movimento> movimentos) {
        Map<String, Item> itens = repositorio.itens().stream().collect(Collectors.toMap(Item::codigo, Function.identity()));
        return movimentos.stream().map(m -> {
            Item i = itens.get(m.codigo());
            boolean estornado = !m.tipo().equals(Estoque.ESTORNO) && repositorio.estornoDe(m.id()).isPresent();
            return new MovimentoVista(m.id(), m.quando(), m.tipo(), m.codigo(), i == null ? m.codigo() : i.nome(), i == null ? "" : i.unidade(),
                    m.deposito(), m.quantidade(), m.valorUnitario() == null ? null : m.valorUnitario().setScale(2, RoundingMode.HALF_UP),
                    m.outroDeposito(), m.chamado(), m.nSemin(), m.estornoDe(), estornado, m.motivo(), m.quem(), m.cargo());
        }).toList();
    }

    private LocalDateTime agora() {
        return LocalDateTime.now(relogio).withNano(0);
    }

    private static String texto(String s) {
        if (s == null) return null;
        String t = s.trim().replaceAll("\\s+", " ");
        return t.isEmpty() ? null : t;
    }

    static String semAcento(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase();
    }

    /** O item pedido não existe: 404. */
    public static class ItemNaoEncontrado extends RuntimeException {
        public ItemNaoEncontrado(String codigo) {
            super("Não encontrei o item " + codigo + ".");
        }
    }
}

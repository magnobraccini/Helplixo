package helplixo.web.estoque;

import helplixo.web.Cargos;
import helplixo.web.edicao.EdicaoController;
import helplixo.web.edicao.EdicaoServico;
import helplixo.web.estoque.Estoque.Item;
import helplixo.web.estoque.EstoqueServico.Aviso;
import helplixo.web.estoque.EstoqueServico.Ficha;
import helplixo.web.estoque.EstoqueServico.ItemVista;
import helplixo.web.estoque.EstoqueServico.MovimentoVista;
import helplixo.web.inventario.InventarioController;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * API do Estoque. Quem faz vem de X-Usuario e X-Cargo (preenchidos pela sessão do login).
 *
 * Leitura (todos os cargos):
 *   GET  /api/estoque/opcoes                 categorias, unidades, depósitos e tipos de movimento
 *   GET  /api/estoque/itens?q=&categoria=&situacao=&inativos=   lista com saldo e situação (abaixo, atencao, ok, sem-minimo, inativo)
 *   GET  /api/estoque/itens/{codigo}         ficha: item, saldos por depósito, movimentos, histórico de preços
 *   GET  /api/estoque/movimentos?de=&ate=&tipo=&chamado=&q=   sem datas: últimos 30 dias
 *   GET  /api/estoque/avisos                 itens abaixo do mínimo nos depósitos do setor (sino e Início)
 *
 * Técnico e Chefe de TI:
 *   POST /api/estoque/saidas                 {tipo, codigo, deposito, quantidade, motivo, chamado}
 *   POST /api/estoque/devolucoes             {codigo, deposito, quantidade, motivo, chamado}
 *   POST /api/estoque/transferencias         {codigo, de, para, quantidade, motivo}
 *
 * Modo edição (X-Chave-Edicao):
 *   POST /api/estoque/itens                  Chefe: cadastrar item
 *   PUT  /api/estoque/itens/{codigo}         Chefe: editar (o código não muda; desativar só com saldo zero)
 *   PUT  /api/estoque/itens/{codigo}/minimo  Chefe: {deposito, minimo}
 *   POST /api/estoque/entradas               Chefe: {origem: nota|contrato, dia, fornecedor, notaFiscal, processo, contrato, deposito, itens}
 *   POST /api/estoque/saldo-inicial          Chefe: {deposito, itens} (a cópia do sistema atual)
 *   POST /api/estoque/movimentos/{id}/estorno  Chefe; o Técnico só no próprio movimento do mesmo dia
 *   POST /api/estoque/importacao?gravar=false  Chefe: a planilha (CSV) do sistema atual no corpo. Sem gravar, só confere
 *                                              e devolve o relatório; gravar=true copia tudo junto (ImportacaoEstoque)
 */
@RestController
@RequestMapping("/api/estoque")
public class EstoqueController {

    private final EstoqueServico estoque;
    private final EdicaoServico edicao;
    private final ImportacaoEstoque importacao;

    public EstoqueController(EstoqueServico estoque, EdicaoServico edicao, ImportacaoEstoque importacao) {
        this.estoque = estoque;
        this.edicao = edicao;
        this.importacao = importacao;
    }

    // ---------- leitura ----------

    @GetMapping("/opcoes")
    public EstoqueServico.Opcoes opcoes() {
        return estoque.opcoes();
    }

    @GetMapping("/itens")
    public List<ItemVista> itens(@RequestParam(required = false) String q, @RequestParam(required = false) String categoria,
                                 @RequestParam(required = false) String situacao, @RequestParam(defaultValue = "false") boolean inativos) {
        return estoque.itens(q, categoria, situacao, inativos);
    }

    @GetMapping("/itens/{codigo}")
    public Ficha ficha(@PathVariable String codigo) {
        return estoque.ficha(codigo);
    }

    @GetMapping("/movimentos")
    public List<MovimentoVista> movimentos(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate,
                                           @RequestParam(required = false) String tipo, @RequestParam(required = false) String chamado,
                                           @RequestParam(required = false) String q) {
        return estoque.movimentos(de, ate, tipo, chamado, q);
    }

    @GetMapping("/avisos")
    public List<Aviso> avisos(@RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        return estoque.avisos(cargo);
    }

    // ---------- dia a dia (Técnico e Chefe de TI) ----------

    @PostMapping("/saidas")
    @ResponseStatus(HttpStatus.CREATED)
    public MovimentoVista saida(@RequestBody EstoqueServico.PedidoSaida pedido,
                                @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                                @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        return estoque.darSaida(pedido, usuario, cargo);
    }

    @PostMapping("/devolucoes")
    @ResponseStatus(HttpStatus.CREATED)
    public MovimentoVista devolucao(@RequestBody EstoqueServico.PedidoDevolucao pedido,
                                    @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                                    @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        return estoque.devolver(pedido, usuario, cargo);
    }

    @PostMapping("/transferencias")
    @ResponseStatus(HttpStatus.CREATED)
    public List<MovimentoVista> transferencia(@RequestBody EstoqueServico.PedidoTransferencia pedido,
                                              @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                                              @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        return estoque.transferir(pedido, usuario, cargo);
    }

    // ---------- modo edição ----------

    @PostMapping("/itens")
    @ResponseStatus(HttpStatus.CREATED)
    public Item cadastrar(@RequestBody EstoqueServico.PedidoItem pedido,
                          @RequestHeader(value = EdicaoController.CABECALHO, required = false) String chave,
                          @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                          @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        edicao.exigir(chave);
        return estoque.cadastrar(pedido, usuario, cargo);
    }

    @PutMapping("/itens/{codigo}")
    public Item editar(@PathVariable String codigo, @RequestBody EstoqueServico.PedidoItem pedido,
                       @RequestHeader(value = EdicaoController.CABECALHO, required = false) String chave,
                       @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                       @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        edicao.exigir(chave);
        return estoque.editar(codigo, pedido, usuario, cargo);
    }

    @PutMapping("/itens/{codigo}/minimo")
    public EstoqueServico.SaldoVista minimo(@PathVariable String codigo, @RequestBody EstoqueServico.PedidoMinimo pedido,
                                            @RequestHeader(value = EdicaoController.CABECALHO, required = false) String chave,
                                            @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                                            @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        edicao.exigir(chave);
        return estoque.definirMinimo(codigo, pedido, usuario, cargo);
    }

    @PostMapping("/entradas")
    @ResponseStatus(HttpStatus.CREATED)
    public EstoqueServico.ResultadoEntrada entrada(@RequestBody EstoqueServico.PedidoEntrada pedido,
                                                   @RequestHeader(value = EdicaoController.CABECALHO, required = false) String chave,
                                                   @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                                                   @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        edicao.exigir(chave);
        return estoque.registrarEntrada(pedido, usuario, cargo);
    }

    @PostMapping("/saldo-inicial")
    @ResponseStatus(HttpStatus.CREATED)
    public List<MovimentoVista> saldoInicial(@RequestBody EstoqueServico.PedidoSaldoInicial pedido,
                                             @RequestHeader(value = EdicaoController.CABECALHO, required = false) String chave,
                                             @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                                             @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        edicao.exigir(chave);
        return estoque.registrarSaldoInicial(pedido, usuario, cargo);
    }

    @PostMapping("/movimentos/{id}/estorno")
    @ResponseStatus(HttpStatus.CREATED)
    public MovimentoVista estorno(@PathVariable long id, @RequestBody(required = false) EstoqueServico.PedidoEstorno pedido,
                                  @RequestHeader(value = EdicaoController.CABECALHO, required = false) String chave,
                                  @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                                  @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        edicao.exigir(chave);
        return estoque.estornar(id, pedido, usuario, cargo);
    }

    /** A cópia do sistema atual (preparada; a transferência real espera a autorização). O corpo é o arquivo CSV como veio. */
    @PostMapping("/importacao")
    public ImportacaoEstoque.Relatorio importacao(@RequestBody(required = false) byte[] arquivo, @RequestParam(defaultValue = "false") boolean gravar,
                                                  @RequestHeader(value = EdicaoController.CABECALHO, required = false) String chave,
                                                  @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                                                  @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        edicao.exigir(chave);
        return gravar ? importacao.importar(arquivo, usuario, cargo) : importacao.conferir(arquivo, usuario, cargo);
    }

    @ExceptionHandler(EstoqueServico.ItemNaoEncontrado.class)
    ResponseEntity<Map<String, List<String>>> naoEncontrado(EstoqueServico.ItemNaoEncontrado e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("erros", List.of(e.getMessage())));
    }
}

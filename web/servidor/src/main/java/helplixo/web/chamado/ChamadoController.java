package helplixo.web.chamado;

import java.time.Clock;
import java.time.LocalDate;
import helplixo.web.Cargos;
import helplixo.web.inventario.InventarioController;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * API de chamados.
 * GET /api/chamados?de=2026-11-01&ate=2026-11-30&status=Aberto
 * Sem datas, devolve os últimos 30 dias (como a tela abre).
 * Todo chamado devolvido vem com o prazo calculado na hora (PrazoServico).
 */
@RestController
@RequestMapping("/api/chamados")
public class ChamadoController {

    private final ChamadoRepositorio repositorio;
    private final ChamadoServico servico;
    private final RegistroChamadoServico registro;
    private final AtribuicaoChamadoServico atribuicao;
    private final PrazoServico prazos;
    private final Clock relogio;

    public ChamadoController(ChamadoRepositorio repositorio, ChamadoServico servico, RegistroChamadoServico registro,
                             AtribuicaoChamadoServico atribuicao, PrazoServico prazos, Clock relogio) {
        this.repositorio = repositorio;
        this.servico = servico;
        this.registro = registro;
        this.atribuicao = atribuicao;
        this.prazos = prazos;
        this.relogio = relogio;
    }

    /** Para abrir o formulário de registro: o próximo número e as listas (setores, problemas, áreas, urgências, ocorrências). */
    @GetMapping("/opcoes")
    public RegistroChamadoServico.Formulario opcoes() {
        return registro.formulario();
    }

    /**
     * Registra um chamado novo (nasce Aberto, com o próximo número).
     * Quem registra: cabeçalhos X-Usuario e X-Cargo, até existir o login. Erro de regra: 422 com {"erros": [...]}.
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Chamado registrar(@RequestBody RegistroChamadoServico.PedidoRegistro pedido,
                             @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                             @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        return prazos.comPrazo(registro.registrar(pedido, usuario, cargo));
    }

    @GetMapping
    public List<Chamado> listar(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate,
            @RequestParam(required = false) String status) {
        LocalDate hoje = LocalDate.now(relogio);
        LocalDate fim = ate != null ? ate : hoje;
        LocalDate inicio = de != null ? de : fim.minusDays(30);
        if (inicio.isAfter(fim)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A data inicial (de) precisa ser antes da final (ate).");
        }
        StatusChamado filtro;
        try {
            filtro = (status == null || status.isBlank() || status.equalsIgnoreCase("Todos")) ? null : StatusChamado.de(status);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        // "ate" inclui o dia inteiro
        return prazos.comPrazo(repositorio.buscar(inicio.atStartOfDay(), fim.plusDays(1).atStartOfDay(), filtro));
    }

    /** Para o sino: chamados que vencem em até 1 hora útil ou já venceram (os do técnico; todos, para o Chefe de TI). */
    @GetMapping("/avisos-prazo")
    public List<PrazoServico.AvisoPrazo> avisosDePrazo(
            @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
            @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        return prazos.avisos(usuario, cargo);
    }

    @GetMapping("/{numero}")
    public Chamado detalhe(@PathVariable String numero) {
        return prazos.comPrazo(carregar(numero));
    }

    private Chamado carregar(String numero) {
        return repositorio.porNumero(numero)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Chamado " + numero + " não encontrado."));
    }

    /** "Assumir chamado": quem assume vira o técnico e o chamado passa a Em andamento. Técnico e Chefe de TI. */
    @PostMapping("/{numero}/assumir")
    public Chamado assumir(@PathVariable String numero,
                           @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                           @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        return prazos.comPrazo(repositorio.comTrava(numero, () -> atribuicao.assumir(carregar(numero), usuario, cargo)));
    }

    /** Escolhe ou troca o técnico (vazio = sem técnico). Corpo: {"tecnico": "Diego"}. Técnico e Chefe de TI. */
    @PutMapping("/{numero}/tecnico")
    public Chamado trocarTecnico(@PathVariable String numero, @RequestBody AtribuicaoChamadoServico.PedidoTecnico pedido,
                                 @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                                 @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        return prazos.comPrazo(repositorio.comTrava(numero, () -> atribuicao.trocarTecnico(carregar(numero), pedido, usuario, cargo)));
    }

    /** "Aguardando solicitante": pausa o prazo. Corpo: {"motivo": "..."}. Técnico do chamado ou Chefe de TI. */
    @PostMapping("/{numero}/pausa")
    public Chamado pausar(@PathVariable String numero, @RequestBody(required = false) PrazoServico.PedidoPausa pedido,
                          @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                          @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        return repositorio.comTrava(numero, () -> prazos.pausar(carregar(numero), pedido, usuario, cargo));
    }

    /** Tira a pausa: o prazo volta a contar. Técnico do chamado ou Chefe de TI. */
    @PostMapping("/{numero}/retomar")
    public Chamado retomar(@PathVariable String numero,
                           @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                           @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        return repositorio.comTrava(numero, () -> prazos.retomar(carregar(numero), usuario, cargo));
    }

    /**
     * O formulário único da aba Resultado: atualiza, fecha ou reabre conforme o status escolhido.
     * Corpo: {"status": "Fechado", "anotacao": "...", "quando": "2026-11-26T10:30", "tecnico": "Magno",
     *         "pecas": [{"codigo": "TON-58A", "deposito": "Depósito da TI", "quantidade": 1}]}
     * As peças (opcional) saem do estoque junto: Técnico e Chefe de TI, do depósito do setor deles.
     * Erro de regra: 422 com {"erros": [...]}.
     */
    @PostMapping("/{numero}/resultado")
    public ChamadoServico.Resultado registrarResultado(@PathVariable String numero, @RequestBody ChamadoServico.PedidoResultado pedido,
                                                       @RequestHeader(value = InventarioController.CABECALHO_USUARIO, required = false) String usuario,
                                                       @RequestHeader(value = Cargos.CABECALHO, required = false) String cargo) {
        // dentro da trava: quem chegou depois relê o chamado (ex.: o outro técnico acabou de fechar).
        // Com peças, a trava do estoque entra depois desta (sempre chamado e depois estoque).
        ChamadoServico.Resultado r = repositorio.comTrava(numero, () -> servico.registrar(carregar(numero), pedido, usuario, cargo));
        return new ChamadoServico.Resultado(prazos.comPrazo(r.chamado()), r.avisos());
    }
}

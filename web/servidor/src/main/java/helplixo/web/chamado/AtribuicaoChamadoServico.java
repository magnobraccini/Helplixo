package helplixo.web.chamado;

import helplixo.web.Cargos;
import helplixo.web.Limites;
import helplixo.web.RegraVioladaException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Assumir o chamado e escolher ou trocar o técnico (regras de negócio, "Perfis e permissões"):
 * só Técnico e Chefe de TI. A Triagem não escolhe técnico.
 * - Assumir: só chamado Aberto; quem assume vira o técnico e o chamado passa a Em andamento.
 * - Trocar: qualquer chamado que não esteja Fechado; o técnico pode ficar vazio ("sem técnico").
 * As duas ações ficam no andamento, com quem fez e quando.
 */
@Service
public class AtribuicaoChamadoServico {

    private static final Set<String> PODEM = Set.of("Técnico", "Chefe de TI");

    private final ChamadoRepositorio repositorio;
    private final Clock relogio;

    public AtribuicaoChamadoServico(ChamadoRepositorio repositorio, Clock relogio) {
        this.repositorio = repositorio;
        this.relogio = relogio;
    }

    public record PedidoTecnico(String tecnico) {}

    public Chamado assumir(Chamado atual, String usuario, String cargo) {
        String quem = conferirQuem(usuario, cargo, "assume chamados");
        if (atual.status() != StatusChamado.ABERTO) {
            throw new RegraVioladaException(List.of("Só dá para assumir um chamado Aberto. Este está " + atual.status().rotulo().toLowerCase() + "."));
        }
        var nota = new Chamado.Anotacao("Assumiu o chamado.", agora(), quem);
        Chamado salvo = atual.com(StatusChamado.EM_ANDAMENTO, atual.andamentoMais(List.of(nota)), null, quem);
        repositorio.salvar(salvo);
        return salvo;
    }

    public Chamado trocarTecnico(Chamado atual, PedidoTecnico pedido, String usuario, String cargo) {
        String quem = conferirQuem(usuario, cargo, "escolhe o técnico");
        if (atual.status() == StatusChamado.FECHADO) {
            throw new RegraVioladaException(List.of("O chamado está fechado: reabra pela aba Resultado para trocar o técnico."));
        }
        String novo = pedido == null || pedido.tecnico() == null || pedido.tecnico().isBlank() ? null : pedido.tecnico().trim();
        String antes = atual.tecnico() == null || atual.tecnico().isBlank() ? null : atual.tecnico();
        if (novo != null && novo.length() > Limites.CURTO) {
            throw new RegraVioladaException(List.of("O nome do técnico passa do limite de " + Limites.CURTO + " letras."));
        }
        if (Objects.equals(novo, antes)) {
            return atual;
        }
        String texto = "Técnico: " + (antes == null ? "ninguém" : antes) + " → " + (novo == null ? "ninguém" : novo) + ".";
        var nota = new Chamado.Anotacao(texto, agora(), quem);
        Chamado salvo = atual.com(atual.status(), atual.andamentoMais(List.of(nota)), atual.fechamento(), novo);
        repositorio.salvar(salvo);
        return salvo;
    }

    private static String conferirQuem(String usuario, String cargo, String acao) {
        if (!Cargos.existe(cargo) || usuario == null || usuario.isBlank()) {
            throw new RegraVioladaException(List.of("Informe quem está fazendo (nome e cargo)."));
        }
        if (!PODEM.contains(cargo)) {
            throw new RegraVioladaException(List.of("O perfil " + cargo + " não " + acao + "."));
        }
        return usuario.trim();
    }

    private LocalDateTime agora() {
        return LocalDateTime.now(relogio).withSecond(0).withNano(0);
    }
}

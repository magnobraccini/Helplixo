package helplixo.web.chamado;

import com.fasterxml.jackson.databind.ObjectMapper;
import helplixo.web.Cargos;
import helplixo.web.cadastro.Cadastro;
import helplixo.web.cadastro.CadastroServico;
import helplixo.web.Limites;
import helplixo.web.RegraVioladaException;
import helplixo.web.inventario.Maquina;
import helplixo.web.inventario.MaquinaRepositorio;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

/**
 * Registro de chamado novo (regras em web/docs/regras-de-negocio.md, "Registro", e na maquete, validarChamado).
 * - Só Triagem e Chefe de TI registram; a Triagem não escolhe técnico.
 * - Nº Semin obrigatório, a não ser "Sem máquina"; a máquina existe e não está baixada.
 * - Setor (da lista ou digitado), contato, problema e descrição obrigatórios. O chamado nasce Aberto, com o próximo número.
 */
@Service
public class RegistroChamadoServico {

    /** As listas do formulário (vêm de um arquivo de dados: são exemplos até existir o banco). */
    public record Opcoes(List<String> setores, List<String> problemas, List<String> areas, List<String> urgencias, List<String> ocorrencias) {}

    /** O que a tela manda; o número e o horário de abertura são dados pelo servidor. */
    public record PedidoRegistro(String nSemin, boolean semMaquina, String setor, String contato, String email, String problema,
                                 String descricao, String observacao, String tecnico, String area, String urgencia, String ocorrencia,
                                 boolean naoComputavel) {}

    /** O que a tela precisa para abrir o formulário: o número que o chamado vai receber e as listas. */
    public record Formulario(String proximoNumero, Opcoes opcoes) {}

    private static final Set<String> PODEM_REGISTRAR = Set.of("Triagem", "Chefe de TI");

    private final ChamadoRepositorio chamados;
    private final MaquinaRepositorio maquinas;
    private final Clock relogio;
    private final Opcoes opcoes;
    private final CadastroServico cadastros;

    public RegistroChamadoServico(ChamadoRepositorio chamados, MaquinaRepositorio maquinas, Clock relogio, ObjectMapper json,
                                  @Value("${helplixo.dados.opcoes-chamado}") Resource arquivo, CadastroServico cadastros) {
        this.cadastros = cadastros;
        this.chamados = chamados;
        this.maquinas = maquinas;
        this.relogio = relogio;
        try (InputStream entrada = arquivo.getInputStream()) {
            this.opcoes = json.readValue(entrada, Opcoes.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Não consegui ler as opções do formulário de chamado: " + arquivo, e);
        }
    }

    public Formulario formulario() {
        return new Formulario(chamados.proximoNumero(), opcoesAtuais());
    }

    /** Setores, problemas, áreas e ocorrências vêm dos cadastros (só os ativos); as urgências continuam fixas (vão definir o prazo). */
    private Opcoes opcoesAtuais() {
        return new Opcoes(cadastros.ativos(Cadastro.SETOR), cadastros.ativos(Cadastro.PROBLEMA), cadastros.ativos(Cadastro.AREA),
                opcoes.urgencias(), cadastros.ativos(Cadastro.OCORRENCIA));
    }

    public Chamado registrar(PedidoRegistro p, String usuario, String cargo) {
        List<String> erros = new ArrayList<>();
        Opcoes opcoes = opcoesAtuais();
        if (!Cargos.existe(cargo) || usuario == null || usuario.isBlank()) {
            throw new RegraVioladaException(List.of("Informe quem está registrando (nome e cargo)."));
        }
        if (!PODEM_REGISTRAR.contains(cargo)) {
            throw new RegraVioladaException(List.of("O perfil " + cargo + " não registra chamados. Peça à Triagem ou ao Chefe de TI."));
        }

        String nSemin = null;
        if (!p.semMaquina()) {
            nSemin = limpo(p.nSemin()).toUpperCase();
            if (nSemin.isEmpty()) {
                erros.add("Informe o Nº Semin da máquina ou marque “Sem máquina”.");
            } else {
                Optional<Maquina> maquina = maquinas.porNSemin(nSemin);
                if (maquina.isEmpty()) {
                    erros.add("A máquina " + nSemin + " não está no inventário. Confira o código ou marque “Sem máquina”.");
                } else if (maquina.get().baixada()) {
                    erros.add("A máquina " + nSemin + " foi baixada (" + maquina.get().baixa().motivo().toLowerCase()
                            + "). Use outra máquina ou marque “Sem máquina”.");
                }
            }
        }
        // Setor: escolhido na lista ou digitado à mão (são muitos). Se bater com a lista, fica a grafia dela.
        String setor = setorNormal(p.setor(), opcoes.setores());
        if (setor.isEmpty()) erros.add("Escolha ou digite o setor - secretaria.");
        Limites.conferir(erros, setor, Limites.CURTO, "O setor");
        String contato = limpo(p.contato());
        if (contato.isEmpty()) erros.add("Informe o contato que pediu.");
        String problema = limpo(p.problema());
        if (problema.isEmpty()) erros.add("Escolha o problema.");
        else if (!opcoes.problemas().contains(problema)) erros.add("O problema " + problema + " não está na lista.");
        String descricao = limpo(p.descricao());
        if (descricao.isEmpty()) erros.add("Escreva a descrição do pedido.");
        String email = limpo(p.email());
        if (!email.isEmpty() && email.indexOf('@') < 1) erros.add("O e-mail parece incompleto.");
        String tecnico = limpo(p.tecnico());
        if (!tecnico.isEmpty() && cargo.equals("Triagem")) erros.add("A Triagem não escolhe o técnico: deixe o campo em branco.");
        String area = escolhido(p.area(), opcoes.areas(), "Sup. Técnico", "A área", erros);
        String urgencia = escolhido(p.urgencia(), opcoes.urgencias(), "Normal", "A urgência", erros);
        String ocorrencia = escolhido(p.ocorrencia(), opcoes.ocorrencias(), "Solicitação", "A ocorrência", erros);
        Limites.conferir(erros, contato, Limites.CURTO, "O contato");
        Limites.conferir(erros, email, Limites.CURTO, "O e-mail");
        Limites.conferir(erros, tecnico, Limites.CURTO, "O técnico");
        Limites.conferir(erros, descricao, Limites.LONGO, "A descrição");
        Limites.conferir(erros, limpo(p.observacao()), Limites.LONGO, "A observação");
        if (!erros.isEmpty()) {
            throw new RegraVioladaException(erros);
        }

        String maquina = nSemin;
        String quem = usuario.trim() + " (" + cargo.toLowerCase() + ")";
        LocalDateTime agora = LocalDateTime.now(relogio).withSecond(0).withNano(0);
        String observacao = limpo(p.observacao());
        return chamados.adicionar(numero -> new Chamado(numero, maquina, setor, contato, email.isEmpty() ? null : email, problema, descricao,
                observacao.isEmpty() ? null : observacao, tecnico.isEmpty() ? null : tecnico, area, StatusChamado.ABERTO, urgencia,
                ocorrencia, p.naoComputavel(), agora, List.of(), null, quem));
    }

    /** Tira espaços sobrando; se for um setor da lista (sem ligar para maiúsculas), usa o nome da lista. */
    private static String setorNormal(String digitado, List<String> setores) {
        String s = limpo(digitado).replaceAll("\\s+", " ");
        return setores.stream().filter(o -> o.equalsIgnoreCase(s)).findFirst().orElse(s);
    }

    private static String limpo(String s) {
        return s == null ? "" : s.trim();
    }

    /** Campo com lista: em branco vale o padrão da maquete; fora da lista é erro. */
    private static String escolhido(String valor, List<String> lista, String padrao, String nome, List<String> erros) {
        String v = limpo(valor);
        if (v.isEmpty()) return padrao;
        if (!lista.contains(v)) erros.add(nome + " " + v + " não está na lista.");
        return v;
    }
}

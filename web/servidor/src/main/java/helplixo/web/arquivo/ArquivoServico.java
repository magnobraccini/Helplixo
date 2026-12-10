package helplixo.web.arquivo;

import helplixo.web.trilha.Evento;
import helplixo.web.trilha.Trilha;
import helplixo.web.Cargos;
import helplixo.web.RegraVioladaException;
import helplixo.web.chamado.Chamado;
import helplixo.web.chamado.ChamadoRepositorio;
import helplixo.web.chamado.StatusChamado;
import helplixo.web.inventario.MaquinaRepositorio;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Anexos dos chamados e das máquinas (PROJECAO.md, fase 1, item 1). Cada arquivo passa pela ConferenciaDeArquivo
 * (as mesmas regras dos processos) e depois pelas regras do dono:
 * - Chamado: qualquer cargo anexa enquanto ele está aberto ou em andamento; fechado, só o Chefe de TI. A trava do chamado
 *   faz dois envios ao mesmo tempo esperarem um pelo outro (limite total e arquivo repetido conferidos sem corrida).
 * - Máquina: exige o modo edição (conferido no controller), como editar a máquina; a mesma trava, com outra chave.
 * - Em todos: o mesmo arquivo (mesmo hash) não entra duas vezes no mesmo dono; limite total por dono igual ao do processo.
 * - Apagar: só quem enviou ou o Chefe de TI (em chamado fechado, só o Chefe).
 */
@Service
public class ArquivoServico {

    static final String CHEFE = "Chefe de TI";

    private final ArquivoRepositorio arquivos;
    private final ChamadoRepositorio chamados;
    private final MaquinaRepositorio maquinas;
    private final Clock relogio;
    private final Trilha trilha;
    private final long maximoArquivo, maximoDono;

    /** maximo-mb e maximo-processo-mb (demonstração na nuvem) valem também aqui: o limite por dono é o do processo. */
    public ArquivoServico(ArquivoRepositorio arquivos, ChamadoRepositorio chamados, MaquinaRepositorio maquinas, Clock relogio,
                          @Value("${helplixo.anexos.maximo-mb:0}") long maximoMb,
                          @Value("${helplixo.anexos.maximo-processo-mb:0}") long maximoDonoMb, Trilha trilha) {
        this.trilha = trilha;
        this.arquivos = arquivos;
        this.chamados = chamados;
        this.maquinas = maquinas;
        this.relogio = relogio;
        long mb = ConferenciaDeArquivo.MB, total = ConferenciaDeArquivo.LIMITE_TOTAL;
        this.maximoArquivo = maximoMb > 0 ? maximoMb * mb : Long.MAX_VALUE;
        this.maximoDono = maximoDonoMb > 0 ? Math.min(maximoDonoMb * mb, total) : total;
    }

    // ---------- chamados ----------

    public List<Arquivo> doChamado(String numero) {
        return arquivos.doDono(Arquivo.CHAMADO, chamado(numero).numero());
    }

    public Arquivo doChamado(String numero, UUID id) {
        return existente(Arquivo.CHAMADO, chamado(numero).numero(), id);
    }

    public Arquivo anexarAoChamado(String numero, String nome, String tipo, byte[] dados, String usuario, String cargo) {
        String quem = quem(usuario, cargo);
        return chamados.comTrava(numero, () -> {
            Chamado c = chamado(numero);
            if (c.status() == StatusChamado.FECHADO && !CHEFE.equals(cargo)) {
                throw new RegraVioladaException(List.of("O chamado está fechado: só o Chefe de TI pode anexar arquivos nele."));
            }
            return guardar(Arquivo.CHAMADO, c.numero(), nome, tipo, dados, quem);
        });
    }

    public void apagarDoChamado(String numero, UUID id, String usuario, String cargo) {
        String quem = quem(usuario, cargo);
        chamados.comTrava(numero, () -> {
            Chamado c = chamado(numero);
            Arquivo a = existente(Arquivo.CHAMADO, c.numero(), id);
            if (c.status() == StatusChamado.FECHADO && !CHEFE.equals(cargo)) {
                throw new RegraVioladaException(List.of("O chamado está fechado: só o Chefe de TI pode apagar arquivos dele."));
            }
            apagar(a, quem, cargo);
            return null;
        });
    }

    // ---------- máquinas ----------

    public List<Arquivo> daMaquina(String nSemin) {
        return arquivos.doDono(Arquivo.MAQUINA, maquina(nSemin));
    }

    public Arquivo daMaquina(String nSemin, UUID id) {
        return existente(Arquivo.MAQUINA, maquina(nSemin), id);
    }

    /**
     * O modo edição já foi conferido. A mesma trava dos chamados, com a chave "maquina:Nº Semin": dois envios para a
     * mesma máquina esperam um pelo outro (também entre cópias do servidor, no banco).
     */
    public Arquivo anexarAMaquina(String nSemin, String nome, String tipo, byte[] dados, String usuario) {
        String quem = usuario == null || usuario.isBlank() ? "não identificado" : usuario.trim();
        String id = maquina(nSemin);
        return chamados.comTrava("maquina:" + id, () -> guardar(Arquivo.MAQUINA, id, nome, tipo, dados, quem));
    }

    public void apagarDaMaquina(String nSemin, UUID id, String usuario, String cargo) {
        String n = maquina(nSemin);
        chamados.comTrava("maquina:" + n, () -> {
            apagar(existente(Arquivo.MAQUINA, n, id), usuario == null ? "" : usuario.trim(), cargo);
            return null;
        });
    }

    // ---------- comum ----------

    public byte[] conteudo(Arquivo a) {
        byte[] c = arquivos.conteudo(a.id());
        if (c == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "O conteúdo do arquivo não foi encontrado.");
        return c;
    }

    private Arquivo guardar(String dono, String donoId, String nomeOriginal, String tipo, byte[] dados, String quem) {
        ConferenciaDeArquivo.Conferido ok = ConferenciaDeArquivo.conferir(nomeOriginal, dados, maximoArquivo);
        List<Arquivo> atuais = arquivos.doDono(dono, donoId);
        atuais.stream().filter(a -> a.hash().equals(ok.hash())).findFirst().ifPresent(a -> {
            throw new RegraVioladaException(List.of("Este arquivo já está anexado, com o nome " + a.nome() + "."));
        });
        long usado = atuais.stream().mapToLong(Arquivo::tamanho).sum();
        if (usado + dados.length > maximoDono) {
            String qual = dono.equals(Arquivo.CHAMADO) ? "O chamado" : "A máquina";
            throw new RegraVioladaException(List.of(qual + " passaria de " + (maximoDono / ConferenciaDeArquivo.MB) + " MB em anexos (já tem "
                    + ConferenciaDeArquivo.tamanhoLegivel(usado) + ")."));
        }
        Arquivo a = new Arquivo(UUID.randomUUID(), dono, donoId, ok.nome(), ok.categoria(), tipo == null || tipo.isBlank() ? "application/octet-stream" : tipo,
                dados.length, ok.hash(), quem, LocalDateTime.now(relogio));
        arquivos.guardar(a, dados);
        trilha.registrar(Evento.ANEXO, "anexou", objeto(dono, donoId), a.nome() + " (" + ConferenciaDeArquivo.tamanhoLegivel(a.tamanho()) + ")");
        return a;
    }

    private void apagar(Arquivo a, String quem, String cargo) {
        if (!a.quem().equalsIgnoreCase(quem) && !CHEFE.equals(cargo)) {
            throw new RegraVioladaException(List.of("Só quem enviou (" + a.quem() + ") ou o Chefe de TI pode apagar este arquivo."));
        }
        arquivos.apagar(a.id());
        trilha.registrar(Evento.ANEXO, "apagou o anexo", objeto(a.dono(), a.donoId()), a.nome() + ", enviado por " + a.quem());
    }

    private static String objeto(String dono, String donoId) {
        return (Arquivo.CHAMADO.equals(dono) ? "chamado " : "máquina ") + donoId;
    }

    private static String quem(String usuario, String cargo) {
        if (usuario == null || usuario.isBlank() || !Cargos.existe(cargo)) {
            throw new RegraVioladaException(List.of("Informe quem está fazendo (nome e cargo)."));
        }
        return usuario.trim();
    }

    private Chamado chamado(String numero) {
        return chamados.porNumero(numero).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Chamado não encontrado."));
    }

    private String maquina(String nSemin) {
        return maquinas.porNSemin(nSemin).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Máquina não encontrada.")).nSemin();
    }

    private Arquivo existente(String dono, String donoId, UUID id) {
        return arquivos.porId(dono, donoId, id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Arquivo não encontrado."));
    }
}

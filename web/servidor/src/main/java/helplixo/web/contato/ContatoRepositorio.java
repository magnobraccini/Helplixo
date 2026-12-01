package helplixo.web.contato;

import java.time.LocalDate;
import java.util.List;

/**
 * Contatos internos (ramais) e externos (fornecedores e contratos).
 * Versões: ContatoRepositorioMemoria (testes) e ContatoRepositorioBanco (perfil "banco").
 */
public interface ContatoRepositorio {

    /** Pessoa ou sala com ramal. O ramal pode ser compartilhado por várias pessoas. */
    record Interno(String nome, String setor, String andar, String ramal, String email) {
        /** "Tributação - SEFAZ" -> "SEFAZ". */
        public String secretaria() {
            int i = setor == null ? -1 : setor.lastIndexOf(" - ");
            return i < 0 ? setor : setor.substring(i + 3);
        }
    }

    /** Fornecedor ou prestador, com o contrato e o vencimento. */
    record Externo(String categoria, String empresa, String servico, String contato, String telefone, String email,
                   String contrato, LocalDate vence) {}

    List<Interno> internos();

    List<Externo> externos();

    void adicionar(Interno c);

    void adicionar(Externo c);
}

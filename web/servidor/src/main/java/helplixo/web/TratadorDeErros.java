package helplixo.web;

import com.fasterxml.jackson.core.exc.StreamConstraintsException;
import helplixo.web.edicao.EdicaoServico;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.ErrorResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Respostas de erro num formato só: {"erros": ["...", "..."]}.
 * A tela mostra cada item como uma linha da lista de erros.
 * Regra: a mensagem é sempre em português e nunca mostra detalhes internos (classe, SQL, caminho de arquivo).
 * Os detalhes de um erro inesperado ficam só no log do servidor.
 */
@RestControllerAdvice
public class TratadorDeErros {

    private static final Logger log = LoggerFactory.getLogger(TratadorDeErros.class);

    private static ResponseEntity<Map<String, List<String>>> erro(HttpStatusCode status, String mensagem) {
        return ResponseEntity.status(status).body(Map.of("erros", List.of(mensagem)));
    }

    @ExceptionHandler(RegraVioladaException.class)
    ResponseEntity<Map<String, List<String>>> regra(RegraVioladaException e) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(Map.of("erros", e.erros()));
    }

    /** Senha errada: 401 · espere: 429 · modo edição não configurado: 503. */
    @ExceptionHandler(EdicaoServico.EntradaRecusada.class)
    ResponseEntity<Map<String, List<String>>> entradaRecusada(EdicaoServico.EntradaRecusada e) {
        HttpStatus status = switch (e.motivo()) {
            case SENHA_ERRADA -> HttpStatus.UNAUTHORIZED;
            case ESPERAR -> HttpStatus.TOO_MANY_REQUESTS;
            case DESLIGADO -> HttpStatus.SERVICE_UNAVAILABLE;
        };
        return erro(status, e.getMessage());
    }

    /** Ação de edição sem a chave de edição válida: 403. */
    @ExceptionHandler(EdicaoServico.SemEdicaoException.class)
    ResponseEntity<Map<String, List<String>>> semEdicao(EdicaoServico.SemEdicaoException e) {
        return erro(HttpStatus.FORBIDDEN, e.getMessage());
    }

    /** Os "não encontrado" e "pedido errado" dos controllers: mesmo formato, com a mensagem que eles escreveram. */
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, List<String>>> status(ResponseStatusException e) {
        String mensagem = e.getReason() != null ? e.getReason() : "Não foi possível atender o pedido.";
        return erro(e.getStatusCode(), mensagem);
    }

    /** Arquivo maior que o servidor aceita receber (spring.servlet.multipart.*). */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String, List<String>>> arquivoGrande(MaxUploadSizeExceededException e) {
        return erro(HttpStatus.PAYLOAD_TOO_LARGE, "O arquivo é grande demais para este servidor.");
    }

    /** Envio de arquivo quebrado no meio (conexão caiu) ou sem o campo "arquivo". */
    @ExceptionHandler({MultipartException.class, MissingServletRequestPartException.class})
    ResponseEntity<Map<String, List<String>>> envioQuebrado(Exception e) {
        return erro(HttpStatus.BAD_REQUEST, "O arquivo não chegou inteiro. Tente enviar de novo.");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, List<String>>> corpoInvalido(HttpMessageNotReadableException e) {
        if (causa(e, StreamConstraintsException.class) || causa(e, CorpoGrandeException.class)) {
            return erro(HttpStatus.PAYLOAD_TOO_LARGE, "O texto enviado é grande demais.");
        }
        return erro(HttpStatus.BAD_REQUEST, "Os dados enviados estão num formato inválido. Confira a data e a hora (ex.: 2026-11-26T10:30).");
    }

    /** Ex.: /api/processos/abc (não é um código válido) ou ?de=ontem (não é uma data). */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Map<String, List<String>>> tipoErrado(MethodArgumentTypeMismatchException e) {
        return erro(HttpStatus.BAD_REQUEST, "O valor de \"" + e.getName() + "\" está num formato inválido.");
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    ResponseEntity<Map<String, List<String>>> faltaParametro(MissingServletRequestParameterException e) {
        return erro(HttpStatus.BAD_REQUEST, "Falta informar \"" + e.getParameterName() + "\".");
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<Map<String, List<String>>> faltaCabecalho(MissingRequestHeaderException e) {
        return erro(HttpStatus.BAD_REQUEST, "Falta informar \"" + e.getHeaderName() + "\".");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<Map<String, List<String>>> metodoErrado(HttpRequestMethodNotSupportedException e) {
        return erro(HttpStatus.METHOD_NOT_ALLOWED, "Este endereço não aceita " + e.getMethod() + ".");
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<Map<String, List<String>>> formatoErrado(HttpMediaTypeNotSupportedException e) {
        return erro(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Os dados precisam ir no formato JSON (ou como arquivo, no envio de anexos).");
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<Map<String, List<String>>> naoExiste(NoResourceFoundException e) {
        return erro(HttpStatus.NOT_FOUND, "Endereço não encontrado.");
    }

    /** Duas pessoas gravando a mesma coisa ao mesmo tempo (ex.: o mesmo login) ou um vínculo que sumiu no meio. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, List<String>>> conflito(DataIntegrityViolationException e) {
        log.warn("Conflito ao gravar: {}", e.getMostSpecificCause().getMessage());
        return erro(HttpStatus.CONFLICT, "Outra pessoa alterou estes dados ao mesmo tempo. Atualize a tela e tente de novo.");
    }

    /** Banco ocupado ou acordando (o gratuito "dorme"): vale tentar de novo em instantes. */
    @ExceptionHandler(TransientDataAccessException.class)
    ResponseEntity<Map<String, List<String>>> bancoOcupado(TransientDataAccessException e) {
        log.warn("Banco indisponível no momento: {}", e.getMessage());
        return erro(HttpStatus.SERVICE_UNAVAILABLE, "O banco de dados está ocupado. Tente de novo em alguns segundos.");
    }

    /** Qualquer outro erro: a pessoa vê uma mensagem simples; o detalhe vai só para o log. */
    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, List<String>>> inesperado(Exception e) {
        if (e instanceof ErrorResponse padrao && padrao.getStatusCode().is4xxClientError()) {
            // outros "pedido errado" do próprio Spring (ex.: 406): mantém o código, sem detalhes
            return erro(padrao.getStatusCode(), "Não foi possível atender o pedido.");
        }
        log.error("Erro inesperado", e);
        return erro(HttpStatus.INTERNAL_SERVER_ERROR, "Algo deu errado no servidor. Tente de novo; se continuar, avise a TI.");
    }

    private static boolean causa(Throwable e, Class<? extends Throwable> tipo) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (tipo.isInstance(t)) return true;
            if (t.getCause() == t) break;
        }
        return false;
    }
}

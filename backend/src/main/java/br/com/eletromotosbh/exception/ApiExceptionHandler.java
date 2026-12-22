package br.com.eletromotosbh.exception;

import java.util.Map;
import java.util.TreeMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.DisconnectedClientHelper;

/**
 * Converte exceções em respostas {@link ApiError} com mensagens em português.
 * Detalhes técnicos vão apenas para o log do servidor.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> tratarValidacao(
            MethodArgumentNotValidException exception) {

        Map<String, String> campos = new TreeMap<>();

        for (var erro : exception.getBindingResult().getFieldErrors()) {
            campos.putIfAbsent(
                    erro.getField(),
                    erro.getDefaultMessage());
        }

        return resposta(HttpStatus.BAD_REQUEST, "Confira os campos informados", campos);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiError> tratarErroDeStatus(
            ResponseStatusException exception) {

        String mensagem = exception.getReason();

        if (mensagem == null) {
            mensagem = "Não foi possível concluir a solicitação";
        }

        if (exception.getStatusCode().is5xxServerError()) {
            log.error("Erro ao processar a solicitação: {}", mensagem, exception);
        }

        return ResponseEntity
                .status(exception.getStatusCode())
                .headers(exception.getHeaders())
                .body(new ApiError(exception.getStatusCode().value(), mensagem, Map.of()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> tratarArquivoMuitoGrande(
            MaxUploadSizeExceededException exception) {
        return resposta(HttpStatus.CONTENT_TOO_LARGE, "O vídeo deve ter no máximo 100 MB", Map.of());
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ApiError> tratarParteAusente(
            MissingServletRequestPartException exception) {
        return resposta(
                HttpStatus.BAD_REQUEST,
                "Envie a parte obrigatória: " + exception.getRequestPartName(),
                Map.of());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiError> tratarParametroAusente(
            MissingServletRequestParameterException exception) {
        return resposta(
                HttpStatus.BAD_REQUEST,
                "Informe o campo obrigatório: " + exception.getParameterName(),
                Map.of());
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<ApiError> tratarRequisicaoInvalida(Exception exception) {
        return resposta(
                HttpStatus.BAD_REQUEST,
                "Os dados enviados são inválidos. Confira os campos e tente novamente",
                Map.of());
    }

    /**
     * Última barreira de integridade: o banco recusou a operação (chave
     * estrangeira, unicidade ou restrição CHECK), normalmente por causa de uma
     * alteração simultânea feita por outro usuário.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> tratarViolacaoDeIntegridade(
            DataIntegrityViolationException exception) {
        log.warn("Operação recusada pelo banco por violação de integridade: {}",
                exception.getMostSpecificCause().getMessage());

        return resposta(
                HttpStatus.CONFLICT,
                "A operação não pode ser concluída porque conflita com outros registros. Atualize a tela e tente novamente",
                Map.of());
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<ApiError> tratarConcorrencia(
            PessimisticLockingFailureException exception) {
        log.warn("Conflito de concorrência: {}", exception.getMessage());

        return resposta(
                HttpStatus.CONFLICT,
                "Outro usuário está alterando este registro. Tente novamente em instantes",
                Map.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> tratarErroInesperado(Exception exception) {
        // Navegador fechou a conexão (ex.: download de vídeo cancelado): nada a responder.
        if (DisconnectedClientHelper.isClientDisconnectedException(exception)) {
            log.debug("Cliente desconectou antes do fim da resposta: {}", exception.getMessage());
            return null;
        }

        // Exceções do próprio Spring (404, 405, 415...) já carregam o status correto.
        if (exception instanceof ErrorResponse erroSpring) {
            HttpStatusCode status = erroSpring.getStatusCode();

            return resposta(
                    status,
                    status.is4xxClientError()
                            ? "Solicitação não suportada"
                            : "Não foi possível concluir a solicitação",
                    Map.of());
        }

        log.error("Erro inesperado ao processar a solicitação", exception);

        return resposta(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Ocorreu um erro inesperado. Tente novamente; se persistir, avise o administrador",
                Map.of());
    }

    private ResponseEntity<ApiError> resposta(
            HttpStatusCode status,
            String mensagem,
            Map<String, String> campos) {
        return ResponseEntity.status(status)
                .body(new ApiError(status.value(), mensagem, campos));
    }
}

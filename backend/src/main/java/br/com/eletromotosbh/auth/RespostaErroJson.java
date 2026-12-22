package br.com.eletromotosbh.auth;

import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Escreve respostas de erro da camada de segurança no mesmo formato do
 * {@code ApiError} usado pelos controllers: {"status", "mensagem", "campos"}.
 */
final class RespostaErroJson {

    private RespostaErroJson() {
    }

    static void escrever(HttpServletResponse response, int status, String mensagem) throws IOException {
        if (response.isCommitted()) {
            return;
        }

        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json");
        response.getWriter().write(
                "{\"status\":" + status
                        + ",\"mensagem\":\"" + escapar(mensagem) + "\""
                        + ",\"campos\":{}}");
    }

    private static String escapar(String texto) {
        return texto.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}

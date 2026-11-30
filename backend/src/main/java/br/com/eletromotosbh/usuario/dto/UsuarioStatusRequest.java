
package br.com.eletromotosbh.usuario.dto;

import jakarta.validation.constraints.NotNull;

public record UsuarioStatusRequest(
        @NotNull(message = "Informe se o usuário está ativo") Boolean ativo) {
}

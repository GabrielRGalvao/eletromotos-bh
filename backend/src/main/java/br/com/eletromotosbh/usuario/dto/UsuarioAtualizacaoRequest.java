
package br.com.eletromotosbh.usuario.dto;

import br.com.eletromotosbh.usuario.PerfilUsuario;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UsuarioAtualizacaoRequest(
        @NotBlank(message = "O nome é obrigatório") @Size(max = 150, message = "O nome deve ter até 150 caracteres") String nome,

        @NotBlank(message = "O e-mail é obrigatório") @Email(message = "Informe um e-mail válido") @Size(max = 255, message = "O e-mail deve ter até 255 caracteres") String email,

        @NotNull(message = "O perfil é obrigatório") PerfilUsuario perfil,

        Long mecanicoId) {
}

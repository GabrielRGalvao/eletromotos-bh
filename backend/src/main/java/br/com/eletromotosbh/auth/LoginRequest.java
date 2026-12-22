package br.com.eletromotosbh.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "Informe o e-mail")
        @Email(message = "Informe um e-mail válido")
        String email,

        @NotBlank(message = "Informe a senha")
        @Size(max = 200, message = "Senha inválida")
        String senha
) {
    /** Remove espaços colados junto ao e-mail antes da validação. */
    public LoginRequest {
        email = email == null ? null : email.trim();
    }
}
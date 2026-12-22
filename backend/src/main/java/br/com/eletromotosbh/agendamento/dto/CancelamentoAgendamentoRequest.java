package br.com.eletromotosbh.agendamento.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CancelamentoAgendamentoRequest(
        @NotBlank(message = "Informe o motivo do cancelamento")
        @Size(max = 500, message = "O motivo deve ter no máximo 500 caracteres")
        String motivo
) {
}

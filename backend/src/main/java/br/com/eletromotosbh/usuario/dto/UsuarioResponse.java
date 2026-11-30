
package br.com.eletromotosbh.usuario.dto;

import br.com.eletromotosbh.usuario.PerfilUsuario;

import java.time.Instant;

public record UsuarioResponse(
        Long id,
        String nome,
        String email,
        PerfilUsuario perfil,
        boolean ativo,
        Long mecanicoId,
        String mecanicoNome,
        Instant dataCadastro) {
}

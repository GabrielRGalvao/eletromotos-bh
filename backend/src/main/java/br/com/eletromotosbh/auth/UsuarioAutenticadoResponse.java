
package br.com.eletromotosbh.auth;

import br.com.eletromotosbh.usuario.PerfilUsuario;

public record UsuarioAutenticadoResponse(
                Long id,
                String nome,
                String email,
                PerfilUsuario perfil,
                Long mecanicoId) {
}

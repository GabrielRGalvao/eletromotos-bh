
package br.com.eletromotosbh.auth;

import br.com.eletromotosbh.usuario.PerfilUsuario;
import br.com.eletromotosbh.usuario.UsuarioRepository;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class UsuarioDetailsService implements UserDetailsService {

    private final UsuarioRepository usuarioRepository;

    public UsuarioDetailsService(UsuarioRepository usuarioRepository) {
        this.usuarioRepository = usuarioRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        var usuario = usuarioRepository.findByEmailIgnoreCase(email.trim())
                .orElseThrow(() -> new UsernameNotFoundException(
                        "Usuário não encontrado."));

        if (usuario.getSenhaHash() == null
                || usuario.getSenhaHash().isBlank()) {
            throw new UsernameNotFoundException(
                    "Usuário não possui senha cadastrada.");
        }

        boolean mecanicoInativo = usuario.getPerfil() == PerfilUsuario.MECANICO
                && usuarioRepository.existsUsuarioAtivoComMecanicoInativo(
                        usuario.getEmail(),
                        PerfilUsuario.MECANICO);

        if (mecanicoInativo) {
            throw new UsernameNotFoundException(
                    "Não é possível acessar o sistema com um cadastro de mecânico inativo.");
        }

        return User.withUsername(usuario.getEmail())
                .password(usuario.getSenhaHash())
                .roles(usuario.getPerfil().name())
                .disabled(!usuario.isAtivo())
                .build();
    }
}

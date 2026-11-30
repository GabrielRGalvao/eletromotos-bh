
package br.com.eletromotosbh.auth;

import br.com.eletromotosbh.usuario.PerfilUsuario;
import br.com.eletromotosbh.usuario.Usuario;
import br.com.eletromotosbh.usuario.UsuarioRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class AdministradorInicializador implements ApplicationRunner {

    private final AdministradorProperties administrador;
    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;

    public AdministradorInicializador(
            AdministradorProperties administrador,
            UsuarioRepository usuarioRepository,
            PasswordEncoder passwordEncoder) {
        this.administrador = administrador;
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (administrador.email() == null || administrador.email().isBlank()
                || administrador.senha() == null || administrador.senha().isBlank()) {
            throw new IllegalStateException(
                    "Defina APP_ADMIN_EMAIL e APP_ADMIN_SENHA no arquivo .env");
        }

        String email = administrador.email().trim().toLowerCase();

        if (usuarioRepository.existsByEmailIgnoreCase(email)) {
            return;
        }

        String nome = administrador.nome();

        if (nome == null || nome.isBlank()) {
            nome = "Administrador";
        }

        var usuario = new Usuario(
                nome,
                email,
                passwordEncoder.encode(administrador.senha()),
                PerfilUsuario.ADMINISTRADOR,
                null);

        usuarioRepository.save(usuario);
    }
}

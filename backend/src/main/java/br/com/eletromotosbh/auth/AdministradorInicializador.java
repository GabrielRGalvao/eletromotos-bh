package br.com.eletromotosbh.auth;

import br.com.eletromotosbh.usuario.PerfilUsuario;
import br.com.eletromotosbh.usuario.Usuario;
import br.com.eletromotosbh.usuario.UsuarioRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Cria o primeiro administrador a partir das variáveis APP_ADMIN_*.
 *
 * Só atua quando o banco ainda não possui nenhum usuário ADMINISTRADOR
 * (ativo ou inativo). Depois disso nunca cria, altera ou recria contas,
 * mesmo que o e-mail do administrador seja modificado pela interface.
 */
@Component
public class AdministradorInicializador implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdministradorInicializador.class);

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
        if (usuarioRepository.existsByPerfil(PerfilUsuario.ADMINISTRADOR)) {
            return;
        }

        if (administrador.email() == null || administrador.email().isBlank()
                || administrador.senha() == null || administrador.senha().isBlank()) {
            throw new IllegalStateException(
                    "Nenhum administrador cadastrado. Defina APP_ADMIN_EMAIL e APP_ADMIN_SENHA no arquivo .env para criar o primeiro acesso.");
        }

        String email = administrador.email().trim().toLowerCase();

        if (usuarioRepository.existsByEmailIgnoreCase(email)) {
            throw new IllegalStateException(
                    "Nenhum administrador cadastrado e o e-mail definido em APP_ADMIN_EMAIL já pertence a outro usuário. Informe outro e-mail.");
        }

        String nome = administrador.nome();

        if (nome == null || nome.isBlank()) {
            nome = "Administrador";
        }

        usuarioRepository.save(new Usuario(
                nome.trim(),
                email,
                passwordEncoder.encode(administrador.senha()),
                PerfilUsuario.ADMINISTRADOR,
                null));

        log.info("Primeiro administrador criado a partir das variáveis APP_ADMIN_*.");
    }
}

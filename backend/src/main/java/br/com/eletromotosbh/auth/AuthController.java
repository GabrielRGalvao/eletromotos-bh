package br.com.eletromotosbh.auth;

import br.com.eletromotosbh.usuario.Usuario;
import br.com.eletromotosbh.usuario.UsuarioRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    /** O BCrypt considera apenas os primeiros 72 bytes da senha. */
    private static final int LIMITE_BYTES_SENHA = 72;

    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final CookieCsrfTokenRepository csrfTokenRepository;
    private final UsuarioRepository usuarioRepository;
    private final ProtecaoLogin protecaoLogin;

    public AuthController(
            AuthenticationManager authenticationManager,
            SecurityContextRepository securityContextRepository,
            CookieCsrfTokenRepository csrfTokenRepository,
            UsuarioRepository usuarioRepository,
            ProtecaoLogin protecaoLogin) {
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
        this.csrfTokenRepository = csrfTokenRepository;
        this.usuarioRepository = usuarioRepository;
        this.protecaoLogin = protecaoLogin;
    }

    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken csrfToken) {
        return Map.of("token", csrfToken.getToken());
    }

    @PostMapping("/login")
    public UsuarioAutenticadoResponse login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {

        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String ip = httpRequest.getRemoteAddr();

        Duration bloqueio = protecaoLogin.tempoDeBloqueio(email, ip);

        if (!bloqueio.isZero()) {
            long minutos = Math.max(1, (bloqueio.toSeconds() + 59) / 60);
            log.warn("Login bloqueado por excesso de tentativas: email={}, ip={}", mascarar(email), ip);

            HttpHeaders cabecalhos = new HttpHeaders();
            cabecalhos.set(HttpHeaders.RETRY_AFTER, String.valueOf(bloqueio.toSeconds()));

            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Muitas tentativas de acesso. Aguarde " + minutos + " minuto(s) e tente novamente.",
                    null) {
                @Override
                public HttpHeaders getHeaders() {
                    return cabecalhos;
                }
            };
        }

        Authentication autenticacao;

        try {
            if (request.senha().getBytes(StandardCharsets.UTF_8).length > LIMITE_BYTES_SENHA) {
                throw new org.springframework.security.authentication.BadCredentialsException("Senha longa demais");
            }

            autenticacao = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(email, request.senha()));
        } catch (AuthenticationException exception) {
            protecaoLogin.registrarFalha(email, ip);
            log.warn("Falha de login: email={}, ip={}, motivo={}",
                    mascarar(email), ip, exception.getClass().getSimpleName());

            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "E-mail ou senha inválidos");
        }

        Usuario usuario = usuarioRepository.findByEmailIgnoreCase(autenticacao.getName())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "E-mail ou senha inválidos"));

        protecaoLogin.registrarSucesso(email);

        httpRequest.getSession(true);
        httpRequest.changeSessionId();
        SessaoUsuario.vincular(httpRequest.getSession(), usuario);

        var contexto = SecurityContextHolder.createEmptyContext();
        contexto.setAuthentication(autenticacao);
        SecurityContextHolder.setContext(contexto);
        securityContextRepository.saveContext(contexto, httpRequest, httpResponse);

        csrfTokenRepository.saveToken(null, httpRequest, httpResponse);

        log.info("Login realizado: usuarioId={}, perfil={}, ip={}", usuario.getId(), usuario.getPerfil(), ip);

        return converter(usuario);
    }

    @GetMapping("/me")
    public UsuarioAutenticadoResponse me(HttpServletRequest request) {
        Long usuarioId = SessaoUsuario.usuarioId(request.getSession(false));

        return java.util.Optional.ofNullable(usuarioId)
                .flatMap(usuarioRepository::findById)
                .map(this::converter)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "Usuário autenticado não encontrado"));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(
            HttpServletRequest request,
            HttpServletResponse response) {

        var sessao = request.getSession(false);

        if (sessao != null) {
            log.info("Logout: usuarioId={}", SessaoUsuario.usuarioId(sessao));
            sessao.invalidate();
        }

        csrfTokenRepository.saveToken(null, request, response);
        SecurityContextHolder.clearContext();
    }

    private UsuarioAutenticadoResponse converter(Usuario usuario) {
        Long mecanicoId = usuario.getMecanico() != null
                ? usuario.getMecanico().getId()
                : null;

        return new UsuarioAutenticadoResponse(
                usuario.getId(),
                usuario.getNome(),
                usuario.getEmail(),
                usuario.getPerfil(),
                mecanicoId);
    }

    /** Mantém nos logs apenas o suficiente para identificar padrões de ataque. */
    static String mascarar(String email) {
        int arroba = email.indexOf('@');

        if (arroba <= 0) {
            return "***";
        }

        return email.charAt(0) + "***" + email.substring(arroba);
    }
}

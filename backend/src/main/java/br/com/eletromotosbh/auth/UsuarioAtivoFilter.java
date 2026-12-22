package br.com.eletromotosbh.auth;

import br.com.eletromotosbh.usuario.PerfilUsuario;
import br.com.eletromotosbh.usuario.Usuario;
import br.com.eletromotosbh.usuario.UsuarioRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Revalida a cada requisição autenticada o usuário dono da sessão:
 * existência, situação ativa, senha não alterada desde o login e, para o
 * perfil MECANICO, mecânico associado ativo. As permissões aplicadas são as
 * do perfil atual no banco, não as gravadas no momento do login.
 */
@Component
public class UsuarioAtivoFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(UsuarioAtivoFilter.class);

    private final UsuarioRepository usuarioRepository;

    public UsuarioAtivoFilter(UsuarioRepository usuarioRepository) {
        this.usuarioRepository = usuarioRepository;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        Authentication autenticacao = SecurityContextHolder.getContext().getAuthentication();

        if (autenticacao == null
                || !autenticacao.isAuthenticated()
                || autenticacao instanceof AnonymousAuthenticationToken) {
            filterChain.doFilter(request, response);
            return;
        }

        HttpSession sessao = request.getSession(false);
        Long usuarioId = SessaoUsuario.usuarioId(sessao);
        Usuario usuario = usuarioId == null ? null : usuarioRepository.findById(usuarioId).orElse(null);

        String motivo = motivoParaEncerrar(sessao, usuario);

        if (motivo != null) {
            log.info("Sessão encerrada ({}): usuarioId={}", motivo, usuarioId);

            SecurityContextHolder.clearContext();

            if (sessao != null) {
                sessao.invalidate();
            }

            RespostaErroJson.escrever(
                    response,
                    HttpServletResponse.SC_UNAUTHORIZED,
                    "Sua sessão foi encerrada. Entre novamente para continuar.");
            return;
        }

        var autenticacaoAtualizada = UsernamePasswordAuthenticationToken.authenticated(
                autenticacao.getPrincipal(),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + usuario.getPerfil().name())));

        autenticacaoAtualizada.setDetails(autenticacao.getDetails());
        SecurityContextHolder.getContext().setAuthentication(autenticacaoAtualizada);

        filterChain.doFilter(request, response);
    }

    private String motivoParaEncerrar(HttpSession sessao, Usuario usuario) {
        if (usuario == null) {
            return "usuário não identificado";
        }

        if (!usuario.isAtivo()) {
            return "usuário inativo";
        }

        if (!SessaoUsuario.credencialConfere(sessao, usuario)) {
            return "senha alterada";
        }

        if (usuario.getPerfil() == PerfilUsuario.MECANICO
                && usuarioRepository.existsByIdAndMecanicoAtivoFalse(usuario.getId())) {
            return "mecânico inativo";
        }

        return null;
    }
}

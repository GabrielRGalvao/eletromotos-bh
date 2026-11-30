
package br.com.eletromotosbh.auth;

import br.com.eletromotosbh.usuario.UsuarioRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class UsuarioAtivoFilter extends OncePerRequestFilter {

    private final UsuarioRepository usuarioRepository;

    public UsuarioAtivoFilter(UsuarioRepository usuarioRepository) {
        this.usuarioRepository = usuarioRepository;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        Authentication autenticacao = SecurityContextHolder.getContext()
                .getAuthentication();

        if (autenticacao != null
                && autenticacao.isAuthenticated()
                && !autenticacao.getPrincipal().equals("anonymousUser")) {

            var usuario = usuarioRepository
                    .findByEmailIgnoreCase(autenticacao.getName())
                    .orElse(null);

            if (usuario == null || !usuario.isAtivo()) {
                SecurityContextHolder.clearContext();

                var sessao = request.getSession(false);
                if (sessao != null) {
                    sessao.invalidate();
                }

                response.sendError(
                        HttpServletResponse.SC_UNAUTHORIZED,
                        "Sessão inválida ou usuário inativo");

                return;
            }

            var authorities = User.withUsername(usuario.getEmail())
                    .password("")
                    .roles(usuario.getPerfil().name())
                    .build()
                    .getAuthorities();

            var autenticacaoAtualizada = UsernamePasswordAuthenticationToken.authenticated(
                    autenticacao.getPrincipal(),
                    autenticacao.getCredentials(),
                    authorities);

            autenticacaoAtualizada.setDetails(autenticacao.getDetails());

            SecurityContextHolder.getContext()
                    .setAuthentication(autenticacaoAtualizada);
        }

        filterChain.doFilter(request, response);
    }
}


package br.com.eletromotosbh.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.util.StringUtils;

import java.util.function.Supplier;

@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(AdministradorProperties.class)
public class SecurityConfig {

        @Bean
        public PasswordEncoder passwordEncoder() {
                return new BCryptPasswordEncoder();
        }

        @Bean
        public AuthenticationManager authenticationManager(
                        UsuarioDetailsService usuarioDetailsService,
                        PasswordEncoder passwordEncoder) {

                var provider = new DaoAuthenticationProvider(usuarioDetailsService);
                provider.setPasswordEncoder(passwordEncoder);

                return new ProviderManager(provider);
        }

        @Bean
        public SecurityContextRepository securityContextRepository() {
                return new HttpSessionSecurityContextRepository();
        }

        @Bean
        public CookieCsrfTokenRepository csrfTokenRepository(
                        @Value("${server.servlet.session.cookie.secure:false}") boolean cookieSecure) {

                var repository = CookieCsrfTokenRepository.withHttpOnlyFalse();

                repository.setCookiePath("/");
                repository.setCookieCustomizer(cookie -> cookie
                                .path("/")
                                .httpOnly(false)
                                .secure(cookieSecure)
                                .sameSite("Lax"));

                return repository;
        }

        @Bean
        public FilterRegistrationBean<UsuarioAtivoFilter> usuarioAtivoFilterRegistration(
                        UsuarioAtivoFilter usuarioAtivoFilter) {

                FilterRegistrationBean<UsuarioAtivoFilter> registration = new FilterRegistrationBean<>(
                                usuarioAtivoFilter);

                registration.setEnabled(false);

                return registration;
        }

        @Bean
        public SecurityFilterChain securityFilterChain(
                        HttpSecurity http,
                        SecurityContextRepository securityContextRepository,
                        CookieCsrfTokenRepository csrfTokenRepository,
                        UsuarioAtivoFilter usuarioAtivoFilter) throws Exception {

                return http
                                .csrf(csrf -> csrf
                                                .csrfTokenRepository(csrfTokenRepository)
                                                .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler()))
                                .httpBasic(basic -> basic.disable())
                                .formLogin(form -> form.disable())
                                .logout(logout -> logout.disable())
                                .securityContext(context -> context
                                                .securityContextRepository(securityContextRepository)
                                                .requireExplicitSave(true))
                                .sessionManagement(session -> session
                                                .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                                .exceptionHandling(exceptions -> exceptions
                                                .authenticationEntryPoint((request, response, excecao) ->
                                                                RespostaErroJson.escrever(
                                                                                response,
                                                                                HttpStatus.UNAUTHORIZED.value(),
                                                                                "Entre no sistema para continuar."))
                                                .accessDeniedHandler((request, response, excecao) ->
                                                                RespostaErroJson.escrever(
                                                                                response,
                                                                                HttpStatus.FORBIDDEN.value(),
                                                                                excecao instanceof CsrfException
                                                                                                ? "Sua sessão de segurança expirou. Recarregue a página e tente novamente."
                                                                                                : "Você não tem permissão para realizar esta operação.")))
                                .authorizeHttpRequests(autorizacoes -> autorizacoes
                                                .requestMatchers(
                                                                "/api/auth/login",
                                                                "/api/auth/csrf",
                                                                "/api/status")
                                                .permitAll()

                                                .requestMatchers("/api/usuarios/**")
                                                .hasRole("ADMINISTRADOR")

                                                .requestMatchers(
                                                                org.springframework.http.HttpMethod.POST,
                                                                "/api/mecanicos")
                                                .hasRole("ADMINISTRADOR")

                                                .requestMatchers(
                                                                org.springframework.http.HttpMethod.PUT,
                                                                "/api/mecanicos/**")
                                                .hasRole("ADMINISTRADOR")

                                                .requestMatchers(
                                                                org.springframework.http.HttpMethod.PATCH,
                                                                "/api/mecanicos/**")
                                                .hasRole("ADMINISTRADOR")

                                                .requestMatchers(
                                                                "/api/clientes/**",
                                                                "/api/agendamentos/**",
                                                                "/api/ordens-servico/**",
                                                                "/api/mecanicos/**")
                                                .authenticated()

                                                .anyRequest().authenticated())
                                .addFilterAfter(
                                                usuarioAtivoFilter,
                                                AnonymousAuthenticationFilter.class)
                                .build();
        }

        private static final class SpaCsrfTokenRequestHandler
                        implements CsrfTokenRequestHandler {

                private final CsrfTokenRequestHandler plain = new CsrfTokenRequestAttributeHandler();

                private final CsrfTokenRequestHandler xor = new XorCsrfTokenRequestAttributeHandler();

                @Override
                public void handle(
                                HttpServletRequest request,
                                HttpServletResponse response,
                                Supplier<CsrfToken> csrfToken) {

                        this.xor.handle(request, response, csrfToken);
                        csrfToken.get();
                }

                @Override
                public String resolveCsrfTokenValue(
                                HttpServletRequest request,
                                CsrfToken csrfToken) {

                        String headerValue = request.getHeader(csrfToken.getHeaderName());

                        return (StringUtils.hasText(headerValue) ? this.plain : this.xor)
                                        .resolveCsrfTokenValue(request, csrfToken);
                }
        }
}

package br.com.eletromotosbh.auth;

import br.com.eletromotosbh.IntegracaoTest;
import br.com.eletromotosbh.usuario.PerfilUsuario;
import br.com.eletromotosbh.usuario.Usuario;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Autenticação real (POST /api/auth/login), sem atalhos de teste para a sessão.
 */
class AutenticacaoTest extends IntegracaoTest {

    /** Cada teste usa um IP próprio para não somar falhas no limite por IP. */
    private static RequestPostProcessor ip(String endereco) {
        return request -> {
            request.setRemoteAddr(endereco);
            return request;
        };
    }

    private ResultActions login(String email, String senha, String ip) throws Exception {
        return mockMvc.perform(post("/api/auth/login").with(csrf()).with(ip(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"senha\":\"%s\"}".formatted(email, senha)));
    }

    private MockHttpSession entrar(Usuario usuario, String ip) throws Exception {
        return (MockHttpSession) login(usuario.getEmail(), SENHA_PADRAO, ip)
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);
    }

    @Test
    void loginCriaSessaoEMeRetornaOUsuario() throws Exception {
        Usuario atendimento = criarUsuario(PerfilUsuario.ATENDIMENTO);

        MockHttpSession sessao = entrar(atendimento, "10.0.0.1");

        mockMvc.perform(get("/api/auth/me").session(sessao))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(atendimento.getId()))
                .andExpect(jsonPath("$.perfil").value("ATENDIMENTO"));
    }

    @Test
    void emailComMaiusculasEEspacosEhAceito() throws Exception {
        Usuario atendimento = criarUsuario(PerfilUsuario.ATENDIMENTO);

        login("  " + atendimento.getEmail().toUpperCase() + " ", SENHA_PADRAO, "10.0.0.2")
                .andExpect(status().isOk());
    }

    @Test
    void credencialInvalidaEUsuarioInexistenteTemAMesmaResposta() throws Exception {
        Usuario atendimento = criarUsuario(PerfilUsuario.ATENDIMENTO);

        login(atendimento.getEmail(), "senha-errada-999", "10.0.0.3")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensagem").value("E-mail ou senha inválidos"));

        login("ninguem-" + UUID.randomUUID() + "@teste.local", "senha-errada-999", "10.0.0.3")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensagem").value("E-mail ou senha inválidos"));
    }

    @Test
    void usuarioInativoNaoEntra() throws Exception {
        Usuario atendimento = criarUsuario(PerfilUsuario.ATENDIMENTO);
        atendimento.inativar();
        usuarioRepository.saveAndFlush(atendimento);

        login(atendimento.getEmail(), SENHA_PADRAO, "10.0.0.4")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensagem").value("E-mail ou senha inválidos"));
    }

    @Test
    void cincoFalhasBloqueiamOEmailMesmoComASenhaCorreta() throws Exception {
        Usuario atendimento = criarUsuario(PerfilUsuario.ATENDIMENTO);

        for (int tentativa = 0; tentativa < ProtecaoLogin.MAXIMO_FALHAS_POR_EMAIL; tentativa++) {
            login(atendimento.getEmail(), "senha-errada-999", "10.0.0.5")
                    .andExpect(status().isUnauthorized());
        }

        login(atendimento.getEmail(), SENHA_PADRAO, "10.0.0.5")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.mensagem").value(
                        org.hamcrest.Matchers.startsWith("Muitas tentativas de acesso")));
    }

    @Test
    void trocaDeSenhaEncerraAsOutrasSessoesMasNaoADeQuemTrocou() throws Exception {
        Usuario admin = criarUsuario(PerfilUsuario.ADMINISTRADOR);
        Usuario atendimento = criarUsuario(PerfilUsuario.ATENDIMENTO);

        MockHttpSession sessaoAdmin = entrar(admin, "10.0.0.6");
        MockHttpSession sessaoAtendimento = entrar(atendimento, "10.0.0.6");

        mockMvc.perform(patch("/api/usuarios/" + atendimento.getId() + "/senha")
                        .session(sessaoAdmin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"senha\":\"nova-senha-segura-1\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/clientes").session(sessaoAtendimento))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensagem").value("Sua sessão foi encerrada. Entre novamente para continuar."));

        // O administrador troca a própria senha e continua conectado.
        mockMvc.perform(patch("/api/usuarios/" + admin.getId() + "/senha")
                        .session(sessaoAdmin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"senha\":\"outra-senha-segura-2\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/clientes").session(sessaoAdmin))
                .andExpect(status().isOk());
    }

    @Test
    void senhaAcimaDe72BytesEhRecusadaComMensagem() throws Exception {
        Usuario admin = criarUsuario(PerfilUsuario.ADMINISTRADOR);
        String senhaComAcentos = "ã".repeat(40); // 40 caracteres, 80 bytes em UTF-8

        mockMvc.perform(patch("/api/usuarios/" + admin.getId() + "/senha")
                        .with(como(admin)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"senha\":\"" + senhaComAcentos + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void logoutEncerraASessao() throws Exception {
        Usuario atendimento = criarUsuario(PerfilUsuario.ATENDIMENTO);
        MockHttpSession sessao = entrar(atendimento, "10.0.0.7");

        mockMvc.perform(post("/api/auth/logout").session(sessao).with(csrf()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/auth/me").session(sessao))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void semCsrfRetornaMensagemDeSessaoDeSegurancaExpirada() throws Exception {
        Usuario atendimento = criarUsuario(PerfilUsuario.ATENDIMENTO);

        mockMvc.perform(post("/api/clientes").with(como(atendimento))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"X\",\"telefone\":\"1\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.mensagem").value(
                        "Sua sessão de segurança expirou. Recarregue a página e tente novamente."));
    }

    @Test
    void semSessaoRetornaMensagemEmPortugues() throws Exception {
        mockMvc.perform(get("/api/clientes"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensagem").value("Entre no sistema para continuar."));
    }

    @Test
    void mascaraEmailNosLogs() {
        org.assertj.core.api.Assertions.assertThat(AuthController.mascarar("gabriel@oficina.com"))
                .isEqualTo("g***@oficina.com");
    }
}

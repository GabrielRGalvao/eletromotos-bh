package br.com.eletromotosbh.auth;

import br.com.eletromotosbh.IntegracaoTest;
import br.com.eletromotosbh.mecanico.Mecanico;
import br.com.eletromotosbh.usuario.PerfilUsuario;
import br.com.eletromotosbh.usuario.Usuario;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Matriz de permissões acordada, verificada na API (o backend é a autoridade final).
 */
class PermissoesTest extends IntegracaoTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/auth/me",
            "/api/clientes",
            "/api/agendamentos",
            "/api/ordens-servico",
            "/api/mecanicos",
            "/api/usuarios",
            "/api/veiculos?clienteId=1"
    })
    void semSessaoRetorna401(String url) throws Exception {
        mockMvc.perform(get(url)).andExpect(status().isUnauthorized());
    }

    @Test
    void statusEhPublico() throws Exception {
        mockMvc.perform(get("/api/status")).andExpect(status().isOk());
    }

    @ParameterizedTest
    @EnumSource(PerfilUsuario.class)
    void todosOsPerfisConsultamOsModulosOperacionais(PerfilUsuario perfil) throws Exception {
        Usuario usuario = criarUsuario(perfil);

        for (String url : new String[] {
                "/api/clientes", "/api/agendamentos", "/api/ordens-servico", "/api/mecanicos" }) {
            mockMvc.perform(get(url).with(como(usuario))).andExpect(status().isOk());
        }
    }

    @ParameterizedTest
    @EnumSource(value = PerfilUsuario.class, names = { "ATENDIMENTO", "MECANICO" })
    void perfisOperacionaisNaoGerenciamUsuariosNemMecanicos(PerfilUsuario perfil) throws Exception {
        Usuario usuario = criarUsuario(perfil);
        Mecanico mecanico = criarMecanico("Mecânico alvo");

        mockMvc.perform(get("/api/usuarios").with(como(usuario)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/mecanicos").with(como(usuario)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Novo\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/mecanicos/" + mecanico.getId()).with(como(usuario)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Outro nome\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/mecanicos/" + mecanico.getId() + "/status")
                        .with(como(usuario)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ativo\":false}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void administradorGerenciaMecanicosEUsuarios() throws Exception {
        Usuario admin = criarUsuario(PerfilUsuario.ADMINISTRADOR);

        mockMvc.perform(get("/api/usuarios").with(como(admin)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/mecanicos").with(como(admin)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Mecânico novo\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void alteracaoSemTokenCsrfEhRecusada() throws Exception {
        Usuario atendimento = criarUsuario(PerfilUsuario.ATENDIMENTO);
        String cliente = "{\"nome\":\"Cliente CSRF\",\"telefone\":\"31988887777\"}";

        mockMvc.perform(post("/api/clientes").with(como(atendimento))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cliente))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/clientes").with(como(atendimento)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cliente))
                .andExpect(status().isCreated());
    }

    @Test
    void sessaoDeUsuarioInativadoPerdeAcesso() throws Exception {
        Usuario atendimento = criarUsuario(PerfilUsuario.ATENDIMENTO);
        atendimento.inativar();
        usuarioRepository.saveAndFlush(atendimento);

        mockMvc.perform(get("/api/clientes").with(como(atendimento)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void sessaoDeUsuarioComMecanicoInativoPerdeAcesso() throws Exception {
        Usuario usuarioMecanico = criarUsuario(PerfilUsuario.MECANICO);
        Mecanico mecanico = usuarioMecanico.getMecanico();
        mecanico.inativar();
        mecanicoRepository.saveAndFlush(mecanico);

        mockMvc.perform(get("/api/clientes").with(como(usuarioMecanico)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void permissoesSeguemOPerfilAtualDoBancoENaoODaSessao() throws Exception {
        Usuario atendimento = criarUsuario(PerfilUsuario.ATENDIMENTO);

        // Sessão alega ADMINISTRADOR, mas o banco diz ATENDIMENTO.
        mockMvc.perform(get("/api/usuarios").with(sessaoDe(atendimento, "ADMINISTRADOR")))
                .andExpect(status().isForbidden());
    }
}

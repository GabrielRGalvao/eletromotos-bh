package br.com.eletromotosbh.usuario;

import br.com.eletromotosbh.IntegracaoTest;
import br.com.eletromotosbh.auth.AdministradorInicializador;
import br.com.eletromotosbh.mecanico.Mecanico;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UsuarioMecanicoRegrasTest extends IntegracaoTest {

    @Autowired
    private AdministradorInicializador administradorInicializador;

    private org.springframework.test.web.servlet.ResultActions alterarStatus(
            Usuario admin, String recurso, Long id, boolean ativo) throws Exception {
        return mockMvc.perform(patch("/api/" + recurso + "/" + id + "/status")
                .with(como(admin)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"ativo\":" + ativo + "}"));
    }

    @Test
    void naoInativaMecanicoComUsuarioAtivoMasPermiteAposInativarOUsuario() throws Exception {
        Usuario admin = criarUsuario(PerfilUsuario.ADMINISTRADOR);
        Usuario usuarioMecanico = criarUsuario(PerfilUsuario.MECANICO);
        Long mecanicoId = usuarioMecanico.getMecanico().getId();

        alterarStatus(admin, "mecanicos", mecanicoId, false)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensagem").value(
                        org.hamcrest.Matchers.containsString("usuário ativo associado")));

        alterarStatus(admin, "usuarios", usuarioMecanico.getId(), false)
                .andExpect(status().isOk());

        alterarStatus(admin, "mecanicos", mecanicoId, false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ativo").value(false));

        alterarStatus(admin, "mecanicos", mecanicoId, true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ativo").value(true));
    }

    @Test
    void naoReativaUsuarioEnquantoOMecanicoAssociadoEstiverInativo() throws Exception {
        Usuario admin = criarUsuario(PerfilUsuario.ADMINISTRADOR);
        Usuario usuarioMecanico = criarUsuario(PerfilUsuario.MECANICO);
        Long mecanicoId = usuarioMecanico.getMecanico().getId();

        alterarStatus(admin, "usuarios", usuarioMecanico.getId(), false).andExpect(status().isOk());
        alterarStatus(admin, "mecanicos", mecanicoId, false).andExpect(status().isOk());

        alterarStatus(admin, "usuarios", usuarioMecanico.getId(), true)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensagem").value(
                        org.hamcrest.Matchers.containsString("Ative primeiro o mecânico")));

        alterarStatus(admin, "mecanicos", mecanicoId, true).andExpect(status().isOk());
        alterarStatus(admin, "usuarios", usuarioMecanico.getId(), true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ativo").value(true));
    }

    @Test
    void administradorNaoInativaAPropriaConta() throws Exception {
        Usuario admin = criarUsuario(PerfilUsuario.ADMINISTRADOR);

        alterarStatus(admin, "usuarios", admin.getId(), false)
                .andExpect(status().isConflict());
    }

    @Test
    void naoRebaixaOUltimoAdministradorAtivo() throws Exception {
        // Deixa apenas um administrador ativo no banco (desfeito ao fim do teste).
        usuarioRepository.findAll().stream()
                .filter(usuario -> usuario.getPerfil() == PerfilUsuario.ADMINISTRADOR)
                .forEach(Usuario::inativar);
        usuarioRepository.flush();

        Usuario unicoAdmin = criarUsuario(PerfilUsuario.ADMINISTRADOR);

        mockMvc.perform(put("/api/usuarios/" + unicoAdmin.getId())
                        .with(como(unicoAdmin)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nome":"Admin","email":"%s","perfil":"ATENDIMENTO"}
                                """.formatted(unicoAdmin.getEmail())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensagem").value(
                        "Não é possível remover o perfil do último administrador ativo"));
    }

    @Test
    void emailDuplicadoEhRecusadoIndependenteDeMaiusculas() throws Exception {
        Usuario admin = criarUsuario(PerfilUsuario.ADMINISTRADOR);
        Usuario existente = criarUsuario(PerfilUsuario.ATENDIMENTO);

        mockMvc.perform(post("/api/usuarios").with(como(admin)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nome":"Outro","email":"%s","senha":"senha-segura-123","perfil":"ATENDIMENTO"}
                                """.formatted(existente.getEmail().toUpperCase())))
                .andExpect(status().isConflict());
    }

    @Test
    void mecanicoNaoPodeTerDoisUsuarios() throws Exception {
        Usuario admin = criarUsuario(PerfilUsuario.ADMINISTRADOR);
        Usuario usuarioMecanico = criarUsuario(PerfilUsuario.MECANICO);

        mockMvc.perform(post("/api/usuarios").with(como(admin)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nome":"Segundo","email":"segundo@teste.local","senha":"senha-segura-123",
                                 "perfil":"MECANICO","mecanicoId":%d}
                                """.formatted(usuarioMecanico.getMecanico().getId())))
                .andExpect(status().isConflict());
    }

    @Test
    void inicializadorNaoRecriaAdministradorQuandoOEmailDoAdminInicialMuda() {
        Usuario adminInicial = usuarioRepository.findByEmailIgnoreCase("admin.testes@eletromotos.local")
                .orElseThrow();
        Mecanico semMecanico = null;
        adminInicial.atualizarDados(
                adminInicial.getNome(), "novo.email@eletromotos.local",
                PerfilUsuario.ADMINISTRADOR, semMecanico);
        usuarioRepository.saveAndFlush(adminInicial);

        long antes = usuarioRepository.count();
        administradorInicializador.run(null);

        assertThat(usuarioRepository.count()).isEqualTo(antes);
        assertThat(usuarioRepository.existsByEmailIgnoreCase("admin.testes@eletromotos.local")).isFalse();
    }
}

package br.com.eletromotosbh.ordemservico;

import br.com.eletromotosbh.IntegracaoTest;
import br.com.eletromotosbh.agendamento.Agendamento;
import br.com.eletromotosbh.mecanico.Mecanico;
import br.com.eletromotosbh.usuario.PerfilUsuario;
import br.com.eletromotosbh.usuario.Usuario;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Cada etapa da OS registra o usuário da sessão, e o histórico não pode ser reescrito. */
class AutoriaOrdemServicoTest extends IntegracaoTest {

    @Autowired
    private JdbcTemplate jdbc;

    private Usuario atendente;
    private Usuario outraAtendente;
    private Usuario mecanico;
    private Usuario admin;
    private Agendamento agendamento;

    private Usuario usuario(String nome, PerfilUsuario perfil, Mecanico vinculado) {
        return usuarioRepository.saveAndFlush(new Usuario(nome, "autoria-" + UUID.randomUUID() + "@teste.local",
                passwordEncoder.encode(SENHA_PADRAO), perfil, vinculado));
    }

    @BeforeEach
    void preparar() {
        Mecanico vinculado = criarMecanico("Mecânico da autoria");
        atendente = usuario("Ana Atendente", PerfilUsuario.ATENDIMENTO, null);
        outraAtendente = usuario("Bia Atendente", PerfilUsuario.ATENDIMENTO, null);
        mecanico = usuario("Caio Mecânico", PerfilUsuario.MECANICO, vinculado);
        admin = usuario("Dora Administradora", PerfilUsuario.ADMINISTRADOR, null);
        agendamento = criarAgendamento(criarVeiculo(criarCliente()), vinculado);
    }

    private Long receber(Usuario quem, String dadosJson) throws Exception {
        MockMultipartFile dados = new MockMultipartFile("dados", "", MediaType.APPLICATION_JSON_VALUE,
                dadosJson.getBytes(StandardCharsets.UTF_8));
        MockMultipartFile video = new MockMultipartFile("video", "entrada.mp4", "video/mp4",
                OrdemServicoFluxoTest.CONTEUDO_MP4);

        String corpo = mockMvc.perform(multipart("/api/ordens-servico/receber-agendamento/" + agendamento.getId())
                        .file(dados).file(video).with(como(quem)).with(csrf()))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        return ((Number) JsonPath.read(corpo, "$.id")).longValue();
    }

    private ResultActions patchJson(Usuario quem, String url, String json) throws Exception {
        return mockMvc.perform(patch(url).with(como(quem)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions entregar(Usuario quem, Long id, String... parametrosExtras) throws Exception {
        var requisicao = multipart("/api/ordens-servico/" + id + "/entrega")
                .file(new MockMultipartFile("video", "saida.mp4", "video/mp4", OrdemServicoFluxoTest.CONTEUDO_MP4))
                .param("entreguePor", "Funcionário do balcão");
        for (int i = 0; i < parametrosExtras.length; i += 2) {
            requisicao.param(parametrosExtras[i], parametrosExtras[i + 1]);
        }
        return mockMvc.perform(requisicao.with(como(quem)).with(csrf()));
    }

    private Map<String, Object> autoresNoBanco(Long id) {
        return jdbc.queryForMap("""
                SELECT recebido_por_usuario_id, orcamento_registrado_por_usuario_id,
                       decisao_registrada_por_usuario_id, execucao_iniciada_por_usuario_id,
                       concluido_por_usuario_id, entrega_registrada_por_usuario_id
                FROM ordens_servico WHERE id = ?""", id);
    }

    private static final String DADOS_RECEBIMENTO =
            "{\"carregadorRecebido\":true,\"acessoriosRecebidos\":\"Nenhum\"}";

    @Test
    void cadaEtapaRegistraOUsuarioDaSessao() throws Exception {
        Long id = receber(atendente, DADOS_RECEBIMENTO);
        String url = "/api/ordens-servico/" + id;

        patchJson(mecanico, url + "/diagnostico",
                "{\"diagnostico\":\"Bateria\",\"descricaoOrcamento\":\"Troca\",\"valorOrcamento\":100}")
                .andExpect(status().isOk());
        patchJson(outraAtendente, url + "/decisao-orcamento", "{\"aprovado\":true}").andExpect(status().isOk());
        mockMvc.perform(patch(url + "/iniciar-execucao").with(como(mecanico)).with(csrf()))
                .andExpect(status().isOk());
        patchJson(mecanico, url + "/concluir", "{}").andExpect(status().isOk());

        entregar(admin, id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autoria.recebimento").value("Ana Atendente"))
                .andExpect(jsonPath("$.autoria.orcamento").value("Caio Mecânico"))
                .andExpect(jsonPath("$.autoria.decisao").value("Bia Atendente"))
                .andExpect(jsonPath("$.autoria.inicioExecucao").value("Caio Mecânico"))
                .andExpect(jsonPath("$.autoria.conclusao").value("Caio Mecânico"))
                .andExpect(jsonPath("$.autoria.entrega").value("Dora Administradora"))
                // Quem entregou fisicamente continua sendo o nome informado no formulário.
                .andExpect(jsonPath("$.entreguePor").value("Funcionário do balcão"))
                .andExpect(jsonPath("$.videoEntradaUrl").exists())
                .andExpect(jsonPath("$.videoSaidaUrl").exists());

        assertThat(autoresNoBanco(id))
                .containsEntry("recebido_por_usuario_id", atendente.getId())
                .containsEntry("orcamento_registrado_por_usuario_id", mecanico.getId())
                .containsEntry("decisao_registrada_por_usuario_id", outraAtendente.getId())
                .containsEntry("execucao_iniciada_por_usuario_id", mecanico.getId())
                .containsEntry("concluido_por_usuario_id", mecanico.getId())
                .containsEntry("entrega_registrada_por_usuario_id", admin.getId());

        mockMvc.perform(get(url).with(como(atendente)))
                .andExpect(jsonPath("$.autoria.entrega").value("Dora Administradora"));
    }

    @Test
    void autoriaEnviadaPeloNavegadorEhIgnorada() throws Exception {
        Long id = receber(atendente, """
                {"carregadorRecebido":true,"acessoriosRecebidos":"Nenhum",
                 "recebidoPorUsuarioId":%d,"recebidoPor":"Dora Administradora",
                 "autoria":{"recebimento":"Dora Administradora"}}
                """.formatted(admin.getId()));

        assertThat(autoresNoBanco(id)).containsEntry("recebido_por_usuario_id", atendente.getId());

        patchJson(mecanico, "/api/ordens-servico/" + id + "/diagnostico", """
                {"diagnostico":"X","descricaoOrcamento":"Y","valorOrcamento":10,
                 "orcamentoRegistradoPorUsuarioId":%d}
                """.formatted(admin.getId()))
                .andExpect(jsonPath("$.autoria.orcamento").value("Caio Mecânico"));
        patchJson(atendente, "/api/ordens-servico/" + id + "/decisao-orcamento",
                "{\"aprovado\":false,\"decisaoRegistradaPorUsuarioId\":" + admin.getId() + "}")
                .andExpect(jsonPath("$.autoria.decisao").value("Ana Atendente"));

        entregar(outraAtendente, id, "entregaRegistradaPorUsuarioId", admin.getId().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autoria.entrega").value("Bia Atendente"));
    }

    @Test
    void ordemReprovadaRegistraSomenteAsEtapasQueOcorreram() throws Exception {
        Long id = receber(atendente, DADOS_RECEBIMENTO);
        patchJson(mecanico, "/api/ordens-servico/" + id + "/diagnostico",
                "{\"diagnostico\":\"X\",\"descricaoOrcamento\":\"Y\",\"valorOrcamento\":10}");
        patchJson(outraAtendente, "/api/ordens-servico/" + id + "/decisao-orcamento", "{\"aprovado\":false}");

        entregar(admin, id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autoria.decisao").value("Bia Atendente"))
                .andExpect(jsonPath("$.autoria.inicioExecucao").doesNotExist())
                .andExpect(jsonPath("$.autoria.conclusao").doesNotExist())
                .andExpect(jsonPath("$.autoria.entrega").value("Dora Administradora"));
    }

    /** OS gravada antes do controle de autoria: continua sem autor e pode seguir o fluxo. */
    private Long ordemAntigaConcluidaSemAutoria() {
        Long id = jdbc.queryForObject("""
                INSERT INTO ordens_servico (agendamento_id, veiculo_id, mecanico_id, relato_cliente,
                    carregador_recebido, acessorios_recebidos, status, diagnostico, descricao_orcamento,
                    valor_orcamento, orcamento_enviado_em, decisao_orcamento_em, orcamento_aprovado,
                    execucao_iniciada_em, concluido_em)
                SELECT a.id, a.veiculo_id, a.mecanico_id, a.relato_cliente, true, 'Nenhum', 'CONCLUIDO',
                       'D', 'O', 50, now(), now(), true, now(), now()
                FROM agendamentos a WHERE a.id = ?
                RETURNING id""", Long.class, agendamento.getId());
        jdbc.update("UPDATE agendamentos SET status = 'RECEBIDO' WHERE id = ?", agendamento.getId());
        return id;
    }

    @Test
    void ordemAntigaSemAutoriaNaoGanhaAutoresInventados() throws Exception {
        Long id = ordemAntigaConcluidaSemAutoria();

        mockMvc.perform(get("/api/ordens-servico/" + id).with(como(atendente)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autoria.recebimento").doesNotExist())
                .andExpect(jsonPath("$.autoria.conclusao").doesNotExist());

        entregar(atendente, id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ENTREGUE"))
                .andExpect(jsonPath("$.autoria.recebimento").doesNotExist())
                .andExpect(jsonPath("$.autoria.entrega").value("Ana Atendente"));

        assertThat(autoresNoBanco(id))
                .containsEntry("recebido_por_usuario_id", null)
                .containsEntry("concluido_por_usuario_id", null)
                .containsEntry("entrega_registrada_por_usuario_id", atendente.getId());
    }

    @Test
    void apiNaoOfereceEdicaoNemExclusaoDeOrdensMesmoParaAdministrador() throws Exception {
        Long id = receber(atendente, DADOS_RECEBIMENTO);

        mockMvc.perform(delete("/api/ordens-servico/" + id).with(como(admin)).with(csrf()))
                .andExpect(status().isMethodNotAllowed());
        mockMvc.perform(put("/api/ordens-servico/" + id).with(como(admin)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed());

        // Etapa já registrada não é refeita por ninguém.
        patchJson(admin, "/api/ordens-servico/" + id + "/diagnostico",
                "{\"diagnostico\":\"X\",\"descricaoOrcamento\":\"Y\",\"valorOrcamento\":10}").andExpect(status().isOk());
        patchJson(admin, "/api/ordens-servico/" + id + "/diagnostico",
                "{\"diagnostico\":\"Outro\",\"descricaoOrcamento\":\"Outro\",\"valorOrcamento\":1}")
                .andExpect(status().isConflict());

        assertThat(autoresNoBanco(id)).containsEntry("orcamento_registrado_por_usuario_id", admin.getId());
    }

    @Test
    void bancoRecusaReescreverAutoria() throws Exception {
        Long id = receber(atendente, DADOS_RECEBIMENTO);

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE ordens_servico SET recebido_por_usuario_id = ? WHERE id = ?", admin.getId(), id))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("recebido_por_usuario_id");
    }

    @Test
    void bancoRecusaApagarAutoria() throws Exception {
        Long id = receber(atendente, DADOS_RECEBIMENTO);
        patchJson(mecanico, "/api/ordens-servico/" + id + "/diagnostico",
                "{\"diagnostico\":\"X\",\"descricaoOrcamento\":\"Y\",\"valorOrcamento\":10}");

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE ordens_servico SET orcamento_registrado_por_usuario_id = NULL WHERE id = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("orcamento_registrado_por_usuario_id");
    }

    @Test
    void bancoRecusaExcluirOrdem() throws Exception {
        Long id = receber(atendente, DADOS_RECEBIMENTO);

        assertThatThrownBy(() -> jdbc.update("DELETE FROM ordens_servico WHERE id = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void autorPrecisaDeDataDaEtapa() throws Exception {
        Long id = receber(atendente, DADOS_RECEBIMENTO);

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE ordens_servico SET concluido_por_usuario_id = ? WHERE id = ?", mecanico.getId(), id))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_ordens_servico_autoria_com_data");
    }
}

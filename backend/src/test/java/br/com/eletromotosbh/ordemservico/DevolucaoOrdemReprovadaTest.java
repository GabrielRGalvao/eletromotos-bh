package br.com.eletromotosbh.ordemservico;

import br.com.eletromotosbh.IntegracaoTest;
import br.com.eletromotosbh.usuario.PerfilUsuario;
import br.com.eletromotosbh.usuario.Usuario;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Orçamento reprovado: AGUARDANDO_APROVACAO → AGUARDANDO_DEVOLUCAO → ENTREGUE. */
class DevolucaoOrdemReprovadaTest extends IntegracaoTest {

    private Usuario atendimento;
    private Usuario usuarioMecanico;

    @BeforeEach
    void preparar() {
        atendimento = criarUsuario(PerfilUsuario.ATENDIMENTO);
        usuarioMecanico = criarUsuario(PerfilUsuario.MECANICO);
    }

    private Long abrirOrdem() throws Exception {
        var agendamento = criarAgendamento(criarVeiculo(criarCliente()), usuarioMecanico.getMecanico());
        MockMultipartFile dados = new MockMultipartFile("dados", "", MediaType.APPLICATION_JSON_VALUE,
                "{\"carregadorRecebido\":false,\"acessoriosRecebidos\":\"Nenhum\"}".getBytes(StandardCharsets.UTF_8));

        String corpo = mockMvc.perform(multipart("/api/ordens-servico/receber-agendamento/" + agendamento.getId())
                        .file(dados).with(como(atendimento)).with(csrf()))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        return ((Number) JsonPath.read(corpo, "$.id")).longValue();
    }

    private ResultActions patchJson(String url, String json) throws Exception {
        return mockMvc.perform(patch(url).with(como(atendimento)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions orcar(Long id) throws Exception {
        return patchJson("/api/ordens-servico/" + id + "/diagnostico",
                "{\"diagnostico\":\"Motor\",\"descricaoOrcamento\":\"Troca\",\"valorOrcamento\":300}");
    }

    private ResultActions decidir(Long id, boolean aprovado) throws Exception {
        return patchJson("/api/ordens-servico/" + id + "/decisao-orcamento",
                "{\"aprovado\":" + aprovado + ",\"observacao\":\"Cliente achou caro\"}");
    }

    private ResultActions iniciar(Long id) throws Exception {
        return mockMvc.perform(patch("/api/ordens-servico/" + id + "/iniciar-execucao")
                .with(como(atendimento)).with(csrf()));
    }

    private ResultActions concluir(Long id) throws Exception {
        return patchJson("/api/ordens-servico/" + id + "/concluir", "{}");
    }

    private ResultActions devolver(Long id, String responsavel, MockMultipartFile video) throws Exception {
        var requisicao = multipart("/api/ordens-servico/" + id + "/entrega");
        if (responsavel != null) {
            requisicao.param("entreguePor", responsavel);
        }
        if (video != null) {
            requisicao.file(video);
        }
        return mockMvc.perform(requisicao.with(como(atendimento)).with(csrf()));
    }

    private Long ordemReprovada() throws Exception {
        Long id = abrirOrdem();
        orcar(id).andExpect(status().isOk());
        decidir(id, false).andExpect(status().isOk());
        return id;
    }

    @Test
    void reprovacaoVaiDiretoParaAguardandoDevolucaoERegistraADecisao() throws Exception {
        Long id = abrirOrdem();
        orcar(id);

        decidir(id, false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AGUARDANDO_DEVOLUCAO"))
                .andExpect(jsonPath("$.orcamentoAprovado").value(false))
                .andExpect(jsonPath("$.decisaoOrcamentoEm").exists())
                .andExpect(jsonPath("$.observacaoDecisao").value("Cliente achou caro"));
    }

    @Test
    void aprovacaoRegistraOrcamentoAprovado() throws Exception {
        Long id = abrirOrdem();
        orcar(id);

        decidir(id, true)
                .andExpect(jsonPath("$.status").value("APROVADO"))
                .andExpect(jsonPath("$.orcamentoAprovado").value(true));
    }

    @Test
    void reprovadaNaoExecutaNaoConcluiNemRecebeNovaDecisaoOuOrcamento() throws Exception {
        Long id = ordemReprovada();

        iniciar(id).andExpect(status().isConflict());
        concluir(id).andExpect(status().isConflict());
        decidir(id, true).andExpect(status().isConflict());
        orcar(id).andExpect(status().isConflict());
    }

    @Test
    void devolucaoExigeResponsavelEDispensaVideo() throws Exception {
        Long id = ordemReprovada();

        devolver(id, "  ", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensagem").value("Informe o funcionário responsável pela entrega"));

        devolver(id, "Balcão", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ENTREGUE"))
                .andExpect(jsonPath("$.entreguePor").value("Balcão"))
                .andExpect(jsonPath("$.entregueEm").exists())
                .andExpect(jsonPath("$.orcamentoAprovado").value(false))
                .andExpect(jsonPath("$.execucaoIniciadaEm").doesNotExist())
                .andExpect(jsonPath("$.concluidoEm").doesNotExist())
                .andExpect(jsonPath("$.videoSaidaUrl").doesNotExist());

        devolver(id, "Balcão", null).andExpect(status().isConflict());
    }

    @Test
    void devolucaoAceitaVideoDeSaida() throws Exception {
        Long id = ordemReprovada();
        MockMultipartFile video = new MockMultipartFile("video", "saida.mp4", "video/mp4",
                OrdemServicoFluxoTest.CONTEUDO_MP4);

        devolver(id, "Balcão", video)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ENTREGUE"))
                .andExpect(jsonPath("$.videoSaidaUrl").exists());
    }

    @Test
    void entregaNaoPulaEtapas() throws Exception {
        Long id = abrirOrdem();
        devolver(id, "Balcão", null).andExpect(status().isConflict()); // EM_DIAGNOSTICO

        orcar(id);
        devolver(id, "Balcão", null).andExpect(status().isConflict()); // AGUARDANDO_APROVACAO

        decidir(id, true);
        devolver(id, "Balcão", null).andExpect(status().isConflict()); // APROVADO

        iniciar(id);
        devolver(id, "Balcão", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensagem")
                        .value("Somente ordens concluídas ou aguardando devolução podem ser entregues")); // EM_EXECUCAO

        concluir(id);
        devolver(id, "Balcão", null).andExpect(status().isOk());
    }
}

package br.com.eletromotosbh.ordemservico;

import br.com.eletromotosbh.IntegracaoTest;
import br.com.eletromotosbh.agendamento.Agendamento;
import br.com.eletromotosbh.mecanico.Mecanico;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrdemServicoFluxoTest extends IntegracaoTest {

    /** Cabeçalho mínimo de um MP4 (caixa "ftyp"), suficiente para os testes. */
    static final byte[] CONTEUDO_MP4 = new byte[] {
            0, 0, 0, 0x18, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm',
            0, 0, 2, 0, 'i', 's', 'o', 'm', 'i', 's', 'o', '2' };

    private Usuario atendimento;
    private Usuario usuarioMecanico;
    private Agendamento agendamento;

    @BeforeEach
    void preparar() {
        atendimento = criarUsuario(PerfilUsuario.ATENDIMENTO);
        usuarioMecanico = criarUsuario(PerfilUsuario.MECANICO);
        agendamento = criarAgendamento(criarVeiculo(criarCliente()), usuarioMecanico.getMecanico());
    }

    private MockMultipartFile dadosRecebimento() {
        return new MockMultipartFile("dados", "", MediaType.APPLICATION_JSON_VALUE,
                """
                {"carregadorRecebido":true,"acessoriosRecebidos":"Nenhum","observacoesRecebimento":null}
                """.getBytes(StandardCharsets.UTF_8));
    }

    private ResultActions receber(MockMultipartFile... partes) throws Exception {
        var requisicao = multipart("/api/ordens-servico/receber-agendamento/" + agendamento.getId());

        for (MockMultipartFile parte : partes) {
            requisicao.file(parte);
        }

        return mockMvc.perform(requisicao.with(como(atendimento)).with(csrf()));
    }

    private Long abrirOrdem() throws Exception {
        String corpo = receber(dadosRecebimento())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("EM_DIAGNOSTICO"))
                .andReturn().getResponse().getContentAsString();

        return ((Number) JsonPath.read(corpo, "$.id")).longValue();
    }

    private ResultActions patchJson(Usuario usuario, String url, String json) throws Exception {
        return mockMvc.perform(patch(url).with(como(usuario)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions registrarOrcamento(Long id) throws Exception {
        return patchJson(usuarioMecanico, "/api/ordens-servico/" + id + "/diagnostico", """
                {"diagnostico":"Bateria degradada","descricaoOrcamento":"Troca da bateria","valorOrcamento":150.00}
                """);
    }

    private ResultActions entregar(Long id, String entreguePor, MockMultipartFile video) throws Exception {
        var requisicao = multipart("/api/ordens-servico/" + id + "/entrega");

        if (entreguePor != null) {
            requisicao.param("entreguePor", entreguePor);
        }

        if (video != null) {
            requisicao.file(video);
        }

        return mockMvc.perform(requisicao.with(como(atendimento)).with(csrf()));
    }

    @Test
    void fluxoAprovadoCompletoAteAEntrega() throws Exception {
        Long id = abrirOrdem();

        registrarOrcamento(id).andExpect(jsonPath("$.status").value("AGUARDANDO_APROVACAO"));

        patchJson(atendimento, "/api/ordens-servico/" + id + "/decisao-orcamento", "{\"aprovado\":true}")
                .andExpect(jsonPath("$.status").value("APROVADO"));

        mockMvc.perform(patch("/api/ordens-servico/" + id + "/iniciar-execucao")
                        .with(como(atendimento)).with(csrf()))
                .andExpect(jsonPath("$.status").value("EM_EXECUCAO"));

        patchJson(atendimento, "/api/ordens-servico/" + id + "/concluir", "{\"observacoesConclusao\":null}")
                .andExpect(jsonPath("$.status").value("CONCLUIDO"));

        entregar(id, "  Funcionário do balcão  ", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ENTREGUE"))
                .andExpect(jsonPath("$.entreguePor").value("Funcionário do balcão"))
                .andExpect(jsonPath("$.videoSaidaUrl").doesNotExist());
    }

    @Test
    void transicoesForaDeOrdemSaoRecusadas() throws Exception {
        Long id = abrirOrdem();

        mockMvc.perform(patch("/api/ordens-servico/" + id + "/iniciar-execucao")
                        .with(como(atendimento)).with(csrf()))
                .andExpect(status().isConflict());

        patchJson(atendimento, "/api/ordens-servico/" + id + "/concluir", "{}")
                .andExpect(status().isConflict());

        entregar(id, "Balcão", null).andExpect(status().isConflict());

        patchJson(atendimento, "/api/ordens-servico/" + id + "/decisao-orcamento", "{\"aprovado\":true}")
                .andExpect(status().isConflict());

        registrarOrcamento(id).andExpect(status().isOk());
        registrarOrcamento(id).andExpect(status().isConflict());
    }

    @Test
    void reprovadoNaoPodeSerExecutadoNemConcluido() throws Exception {
        Long id = abrirOrdem();
        registrarOrcamento(id);

        patchJson(atendimento, "/api/ordens-servico/" + id + "/decisao-orcamento", "{\"aprovado\":false}")
                .andExpect(jsonPath("$.status").value("AGUARDANDO_DEVOLUCAO"))
                .andExpect(jsonPath("$.orcamentoAprovado").value(false));

        mockMvc.perform(patch("/api/ordens-servico/" + id + "/iniciar-execucao")
                        .with(como(atendimento)).with(csrf()))
                .andExpect(status().isConflict());

        patchJson(atendimento, "/api/ordens-servico/" + id + "/concluir", "{}")
                .andExpect(status().isConflict());
    }

    @Test
    void agendamentoSoPodeSerRecebidoUmaVez() throws Exception {
        abrirOrdem();
        receber(dadosRecebimento()).andExpect(status().isConflict());
    }

    @Test
    void naoRecebeAgendamentoDeMecanicoInativo() throws Exception {
        Mecanico mecanico = usuarioMecanico.getMecanico();
        mecanico.inativar();
        mecanicoRepository.saveAndFlush(mecanico);

        receber(dadosRecebimento())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensagem").value("O mecânico do agendamento está inativo"));
    }

    @Test
    void entregaExigeResponsavel() throws Exception {
        Long id = abrirOrdem();
        registrarOrcamento(id);
        patchJson(atendimento, "/api/ordens-servico/" + id + "/decisao-orcamento", "{\"aprovado\":true}");
        mockMvc.perform(patch("/api/ordens-servico/" + id + "/iniciar-execucao").with(como(atendimento)).with(csrf()));
        patchJson(atendimento, "/api/ordens-servico/" + id + "/concluir", "{}");

        entregar(id, null, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensagem").exists());

        entregar(id, "   ", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensagem").value("Informe o funcionário responsável pela entrega"));
    }

    @Test
    void videoDeEntradaEhGravadoEBaixadoSomenteComSessao() throws Exception {
        MockMultipartFile video = new MockMultipartFile("video", "entrada.mp4", "video/mp4", CONTEUDO_MP4);

        String corpo = receber(dadosRecebimento(), video)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.videoEntradaUrl").exists())
                .andExpect(jsonPath("$.videoEntradaEm").exists())
                .andReturn().getResponse().getContentAsString();

        String url = JsonPath.read(corpo, "$.videoEntradaUrl");

        mockMvc.perform(get(url)).andExpect(status().isUnauthorized());

        mockMvc.perform(get(url).with(como(usuarioMecanico)))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "video/mp4"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(CONTEUDO_MP4));
    }

    @Test
    void videoComTipoNaoPermitidoEhRecusado() throws Exception {
        MockMultipartFile video = new MockMultipartFile("video", "pagina.html", "text/html",
                "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));

        receber(dadosRecebimento(), video)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensagem").value("Envie um vídeo MP4, WebM ou MOV"));
    }

    @Test
    void ordemInexistenteRetorna404() throws Exception {
        mockMvc.perform(get("/api/ordens-servico/999999").with(como(atendimento)))
                .andExpect(status().isNotFound());
    }
}

package br.com.eletromotosbh.agendamento;

import br.com.eletromotosbh.IntegracaoTest;
import br.com.eletromotosbh.mecanico.Mecanico;
import br.com.eletromotosbh.usuario.PerfilUsuario;
import br.com.eletromotosbh.usuario.Usuario;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CancelamentoAgendamentoTest extends IntegracaoTest {

    private Mecanico mecanico;
    private Agendamento agendamento;

    @BeforeEach
    void preparar() {
        mecanico = criarMecanico("Mecânico do cancelamento");
        agendamento = criarAgendamento(criarVeiculo(criarCliente()), mecanico);
    }

    private ResultActions cancelar(Long id, String corpo, RequestPostProcessor... extras) throws Exception {
        var requisicao = patch("/api/agendamentos/" + id + "/cancelar")
                .contentType(MediaType.APPLICATION_JSON).content(corpo);
        for (RequestPostProcessor extra : extras) {
            requisicao.with(extra);
        }
        return mockMvc.perform(requisicao);
    }

    @ParameterizedTest
    @EnumSource(PerfilUsuario.class)
    void todosOsPerfisCancelamComMotivoERegistramAutoria(PerfilUsuario perfil) throws Exception {
        Usuario usuario = criarUsuario(perfil);

        cancelar(agendamento.getId(), "{\"motivo\":\"  Cliente desmarcou por telefone  \"}", como(usuario), csrf())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELADO"))
                .andExpect(jsonPath("$.motivoCancelamento").value("Cliente desmarcou por telefone"))
                .andExpect(jsonPath("$.canceladoPorNome").value(usuario.getNome()))
                .andExpect(jsonPath("$.canceladoEm").exists());

        Agendamento salvo = agendamentoRepository.findById(agendamento.getId()).orElseThrow();
        assertThat(salvo.getStatus()).isEqualTo(StatusAgendamento.CANCELADO);
        assertThat(salvo.getCanceladoPor().getId()).isEqualTo(usuario.getId());
        assertThat(salvo.getCanceladoEm()).isNotNull();
    }

    @Test
    void motivoEhObrigatorioETemLimite() throws Exception {
        Usuario usuario = criarUsuario(PerfilUsuario.ATENDIMENTO);

        cancelar(agendamento.getId(), "{\"motivo\":\"   \"}", como(usuario), csrf())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.motivo").value("Informe o motivo do cancelamento"));

        cancelar(agendamento.getId(), "{}", como(usuario), csrf())
                .andExpect(status().isBadRequest());

        cancelar(agendamento.getId(), "{\"motivo\":\"" + "x".repeat(501) + "\"}", como(usuario), csrf())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.motivo").exists());

        assertThat(agendamentoRepository.findById(agendamento.getId()).orElseThrow().getStatus())
                .isEqualTo(StatusAgendamento.AGENDADO);
    }

    @Test
    void naoCancelaDuasVezesNemDepoisDeRecebido() throws Exception {
        Usuario usuario = criarUsuario(PerfilUsuario.ATENDIMENTO);

        cancelar(agendamento.getId(), "{\"motivo\":\"Desistiu\"}", como(usuario), csrf()).andExpect(status().isOk());
        cancelar(agendamento.getId(), "{\"motivo\":\"De novo\"}", como(usuario), csrf())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensagem").value("Somente agendamentos na situação AGENDADO podem ser cancelados"));

        Agendamento outro = criarAgendamento(criarVeiculo(criarCliente()), mecanico);
        MockMultipartFile dados = new MockMultipartFile("dados", "", MediaType.APPLICATION_JSON_VALUE,
                "{\"carregadorRecebido\":false,\"acessoriosRecebidos\":\"Nenhum\"}".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/ordens-servico/receber-agendamento/" + outro.getId())
                        .file(dados).with(como(usuario)).with(csrf()))
                .andExpect(status().isCreated());

        cancelar(outro.getId(), "{\"motivo\":\"Tarde demais\"}", como(usuario), csrf())
                .andExpect(status().isConflict());
    }

    @Test
    void agendamentoCanceladoNaoPodeSerRecebido() throws Exception {
        Usuario usuario = criarUsuario(PerfilUsuario.ATENDIMENTO);
        cancelar(agendamento.getId(), "{\"motivo\":\"Desistiu\"}", como(usuario), csrf()).andExpect(status().isOk());

        MockMultipartFile dados = new MockMultipartFile("dados", "", MediaType.APPLICATION_JSON_VALUE,
                "{\"carregadorRecebido\":false,\"acessoriosRecebidos\":\"Nenhum\"}".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/ordens-servico/receber-agendamento/" + agendamento.getId())
                        .file(dados).with(como(usuario)).with(csrf()))
                .andExpect(status().isConflict());
    }

    @Test
    void exigeSessaoCsrfEAgendamentoExistente() throws Exception {
        Usuario usuario = criarUsuario(PerfilUsuario.MECANICO);

        cancelar(agendamento.getId(), "{\"motivo\":\"X\"}", csrf()).andExpect(status().isUnauthorized());
        cancelar(agendamento.getId(), "{\"motivo\":\"X\"}", como(usuario)).andExpect(status().isForbidden());
        cancelar(999999L, "{\"motivo\":\"X\"}", como(usuario), csrf()).andExpect(status().isNotFound());
    }
}

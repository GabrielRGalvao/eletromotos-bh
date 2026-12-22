package br.com.eletromotosbh.mecanico;

import br.com.eletromotosbh.IntegracaoTest;
import br.com.eletromotosbh.agendamento.Agendamento;
import br.com.eletromotosbh.usuario.PerfilUsuario;
import br.com.eletromotosbh.usuario.Usuario;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InativacaoMecanicoTest extends IntegracaoTest {

    private Usuario admin;
    private Mecanico mecanico;

    @BeforeEach
    void preparar() {
        admin = criarUsuario(PerfilUsuario.ADMINISTRADOR);
        mecanico = criarMecanico("Mecânico com agenda");
    }

    private ResultActions inativar() throws Exception {
        return mockMvc.perform(patch("/api/mecanicos/" + mecanico.getId() + "/status")
                .with(como(admin)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"ativo\":false}"));
    }

    private ResultActions cancelar(Agendamento agendamento) throws Exception {
        return mockMvc.perform(patch("/api/agendamentos/" + agendamento.getId() + "/cancelar")
                .with(como(admin)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"motivo\":\"Mecânico de férias\"}"));
    }

    @Test
    void bloqueiaComAgendamentosPendentesEInformaAQuantidade() throws Exception {
        var veiculo = criarVeiculo(criarCliente());
        Agendamento primeiro = criarAgendamento(veiculo, mecanico);
        Agendamento segundo = criarAgendamento(veiculo, mecanico);

        inativar()
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensagem").value(
                        "Não é possível inativar este mecânico: existem 2 agendamentos pendentes atribuídos a ele. "
                                + "Receba ou cancele esses agendamentos antes de inativar."));

        cancelar(primeiro).andExpect(status().isOk());

        inativar()
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensagem").value(
                        "Não é possível inativar este mecânico: existe 1 agendamento pendente atribuído a ele. "
                                + "Receba ou cancele esse agendamento antes de inativar."));

        assertThat(mecanicoRepository.findById(mecanico.getId()).orElseThrow().isAtivo()).isTrue();

        cancelar(segundo).andExpect(status().isOk());

        inativar().andExpect(status().isOk()).andExpect(jsonPath("$.ativo").value(false));
    }

    @Test
    void semAgendamentosPendentesInativaNormalmente() throws Exception {
        inativar().andExpect(status().isOk()).andExpect(jsonPath("$.ativo").value(false));
    }

    @Test
    void reativarNaoDependeDeAgendamentos() throws Exception {
        inativar().andExpect(status().isOk());

        mockMvc.perform(patch("/api/mecanicos/" + mecanico.getId() + "/status")
                        .with(como(admin)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"ativo\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ativo").value(true));
    }
}

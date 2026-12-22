package br.com.eletromotosbh.cliente;

import br.com.eletromotosbh.IntegracaoTest;
import br.com.eletromotosbh.usuario.PerfilUsuario;
import br.com.eletromotosbh.usuario.Usuario;
import br.com.eletromotosbh.veiculo.Veiculo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ExclusaoProtegidaTest extends IntegracaoTest {

    private Usuario atendimento;

    @BeforeEach
    void preparar() {
        atendimento = criarUsuario(PerfilUsuario.ATENDIMENTO);
    }

    @Test
    void clienteComVeiculoNaoPodeSerExcluido() throws Exception {
        Cliente cliente = criarCliente();
        criarVeiculo(cliente);

        mockMvc.perform(delete("/api/clientes/" + cliente.getId()).with(como(atendimento)).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensagem").value("Não é possível excluir um cliente com veículos cadastrados"));
    }

    @Test
    void clienteSemVeiculoPodeSerExcluido() throws Exception {
        Cliente cliente = criarCliente();

        mockMvc.perform(delete("/api/clientes/" + cliente.getId()).with(como(atendimento)).with(csrf()))
                .andExpect(status().isNoContent());
    }

    @Test
    void veiculoComAgendamentoNaoPodeSerExcluido() throws Exception {
        Veiculo veiculo = criarVeiculo(criarCliente());
        criarAgendamento(veiculo, criarMecanico("Edson"));

        mockMvc.perform(delete("/api/veiculos/" + veiculo.getId()).with(como(atendimento)).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensagem").value(
                        "Este veículo não pode ser excluído porque possui histórico de agendamentos."));
    }

    @Test
    void veiculoSemHistoricoPodeSerExcluido() throws Exception {
        Veiculo veiculo = criarVeiculo(criarCliente());

        mockMvc.perform(delete("/api/veiculos/" + veiculo.getId()).with(como(atendimento)).with(csrf()))
                .andExpect(status().isNoContent());
    }

    @Test
    void cadastroDeClienteValidaCamposEDevolveMensagensPorCampo() throws Exception {
        mockMvc.perform(post("/api/clientes").with(como(atendimento)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"\",\"telefone\":\"\",\"cpf\":\"123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.nome").exists())
                .andExpect(jsonPath("$.campos.telefone").exists())
                .andExpect(jsonPath("$.campos.cpf").exists());
    }

    @Test
    void jsonMalformadoRetornaErroPadronizado() throws Exception {
        mockMvc.perform(post("/api/clientes").with(como(atendimento)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{nome:"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensagem").exists());
    }
}

package br.com.eletromotosbh.agendamento;

import br.com.eletromotosbh.IntegracaoTest;
import br.com.eletromotosbh.mecanico.Mecanico;
import br.com.eletromotosbh.usuario.PerfilUsuario;
import br.com.eletromotosbh.usuario.Usuario;
import br.com.eletromotosbh.veiculo.Veiculo;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AgendamentoRodizioTest extends IntegracaoTest {

    private static final LocalDate HOJE = LocalDate.now(ZoneId.of("America/Sao_Paulo"));

    private Usuario atendimento;
    private Veiculo veiculo;

    @BeforeEach
    void preparar() {
        // Desconsidera mecânicos de outros cenários: o rodízio usa apenas os ativos.
        mecanicoRepository.findAll().forEach(Mecanico::inativar);
        mecanicoRepository.flush();

        atendimento = criarUsuario(PerfilUsuario.ATENDIMENTO);
        veiculo = criarVeiculo(criarCliente());
    }

    private ResultActions agendar(LocalDate data) throws Exception {
        return mockMvc.perform(post("/api/agendamentos").with(como(atendimento)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"veiculoId":%d,"dataAgendamento":"%s","horaAgendamento":"10:00",
                         "relatoCliente":"Bateria não carrega"}
                        """.formatted(veiculo.getId(), data)));
    }

    private Long mecanicoDoProximoAgendamento() throws Exception {
        String corpo = agendar(HOJE)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        return ((Number) JsonPath.read(corpo, "$.mecanicoId")).longValue();
    }

    @Test
    void distribuiNaOrdemDoRodizioEVoltaAoInicio() throws Exception {
        Mecanico edson = criarMecanico("Edson");
        Mecanico luciano = criarMecanico("Luciano");
        Mecanico gabriel = criarMecanico("Gabriel");

        assertThat(mecanicoDoProximoAgendamento()).isEqualTo(edson.getId());
        assertThat(mecanicoDoProximoAgendamento()).isEqualTo(luciano.getId());
        assertThat(mecanicoDoProximoAgendamento()).isEqualTo(gabriel.getId());
        assertThat(mecanicoDoProximoAgendamento()).isEqualTo(edson.getId());
    }

    @Test
    void inativarOUltimoAtendidoPassaAVezAoSeguinteENaoAoPrimeiro() throws Exception {
        Usuario admin = criarUsuario(PerfilUsuario.ADMINISTRADOR);
        Mecanico edson = criarMecanico("Edson");
        Mecanico luciano = criarMecanico("Luciano");
        Mecanico gabriel = criarMecanico("Gabriel");

        assertThat(mecanicoDoProximoAgendamento()).isEqualTo(edson.getId());

        String corpo = agendar(HOJE).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        assertThat(((Number) JsonPath.read(corpo, "$.mecanicoId")).longValue()).isEqualTo(luciano.getId());

        // Com um agendamento pendente o mecânico não pode ser inativado; cancelado, pode.
        long agendamentoDoLuciano = ((Number) JsonPath.read(corpo, "$.id")).longValue();
        mockMvc.perform(patch("/api/agendamentos/" + agendamentoDoLuciano + "/cancelar")
                        .with(como(atendimento)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"Cliente desmarcou\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/mecanicos/" + luciano.getId() + "/status")
                        .with(como(admin)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ativo\":false}"))
                .andExpect(status().isOk());

        assertThat(mecanicoDoProximoAgendamento()).isEqualTo(gabriel.getId());
        assertThat(mecanicoDoProximoAgendamento()).isEqualTo(edson.getId());
    }

    @Test
    void semMecanicoAtivoRetornaConflito() throws Exception {
        agendar(HOJE).andExpect(status().isConflict());
    }

    @Test
    void naoAceitaDataAnteriorAHoje() throws Exception {
        criarMecanico("Edson");

        agendar(HOJE.minusDays(1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensagem").value("A data do agendamento não pode ser anterior a hoje"));

        agendar(HOJE).andExpect(status().isCreated());
    }

    @Test
    void validaCamposObrigatorios() throws Exception {
        criarMecanico("Edson");

        mockMvc.perform(post("/api/agendamentos").with(como(atendimento)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"veiculoId\":" + veiculo.getId() + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.dataAgendamento").exists())
                .andExpect(jsonPath("$.campos.relatoCliente").exists());
    }
}

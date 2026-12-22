package br.com.eletromotosbh.agendamento;

import br.com.eletromotosbh.agendamento.dto.AgendamentoRequest;
import br.com.eletromotosbh.agendamento.dto.AgendamentoResponse;
import br.com.eletromotosbh.agendamento.dto.CancelamentoAgendamentoRequest;
import br.com.eletromotosbh.cliente.Cliente;
import br.com.eletromotosbh.mecanico.Mecanico;
import br.com.eletromotosbh.mecanico.MecanicoRepository;
import br.com.eletromotosbh.usuario.Usuario;
import br.com.eletromotosbh.usuario.UsuarioRepository;
import br.com.eletromotosbh.veiculo.Veiculo;
import br.com.eletromotosbh.veiculo.VeiculoRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

@Service
public class AgendamentoService {

    private static final Logger log = LoggerFactory.getLogger(AgendamentoService.class);

    private static final ZoneId FUSO_OFICINA = ZoneId.of("America/Sao_Paulo");

    private final AgendamentoRepository agendamentoRepository;
    private final VeiculoRepository veiculoRepository;
    private final MecanicoRepository mecanicoRepository;
    private final ControleRodizioAgendamentoRepository controleRodizioRepository;
    private final UsuarioRepository usuarioRepository;

    public AgendamentoService(
            AgendamentoRepository agendamentoRepository,
            VeiculoRepository veiculoRepository,
            MecanicoRepository mecanicoRepository,
            ControleRodizioAgendamentoRepository controleRodizioRepository,
            UsuarioRepository usuarioRepository) {
        this.agendamentoRepository = agendamentoRepository;
        this.veiculoRepository = veiculoRepository;
        this.mecanicoRepository = mecanicoRepository;
        this.controleRodizioRepository = controleRodizioRepository;
        this.usuarioRepository = usuarioRepository;
    }

    @Transactional
    public AgendamentoResponse cadastrar(AgendamentoRequest request) {
        if (request.dataAgendamento().isBefore(LocalDate.now(FUSO_OFICINA))) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A data do agendamento não pode ser anterior a hoje");
        }

        Veiculo veiculo = veiculoRepository.findById(request.veiculoId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Veículo não encontrado"));

        Mecanico mecanico = definirMecanicoDoRodizio();

        Agendamento agendamento = new Agendamento(
                veiculo,
                mecanico,
                request.dataAgendamento(),
                request.horaAgendamento(),
                request.relatoCliente().trim());

        return converterParaResponse(agendamentoRepository.save(agendamento));
    }

    @Transactional(readOnly = true)
    public List<AgendamentoResponse> listar(LocalDate data, String busca) {
        String buscaNormalizada = busca == null ? "" : busca.trim();
        List<Agendamento> agendamentos;

        if (data == null && buscaNormalizada.isBlank()) {
            agendamentos = agendamentoRepository
                    .findAllByOrderByDataAgendamentoAscHoraAgendamentoAscIdAsc();

        } else if (data != null && buscaNormalizada.isBlank()) {
            agendamentos = agendamentoRepository
                    .findByDataAgendamentoOrderByDataAgendamentoAscHoraAgendamentoAscIdAsc(
                            data);

        } else if (data == null) {
            agendamentos = agendamentoRepository
                    .buscarPorClienteOuTelefone(buscaNormalizada);

        } else {
            agendamentos = agendamentoRepository
                    .buscarPorDataEClienteOuTelefone(
                            data,
                            buscaNormalizada);
        }

        return agendamentos.stream()
                .map(this::converterParaResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public AgendamentoResponse buscarPorId(Long id) {
        Agendamento agendamento = agendamentoRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Agendamento não encontrado"));

        return converterParaResponse(agendamento);
    }

    /**
     * Cancela um agendamento ainda não recebido. O registro é bloqueado para que o
     * cancelamento não concorra com o recebimento do mesmo veículo. O rodízio não
     * é alterado: a vez já consumida pelo agendamento cancelado não é devolvida.
     */
    @Transactional
    public AgendamentoResponse cancelar(
            Long id,
            Long usuarioId,
            CancelamentoAgendamentoRequest request) {
        Agendamento agendamento = agendamentoRepository.buscarParaRecebimento(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Agendamento não encontrado"));

        if (agendamento.getStatus() != StatusAgendamento.AGENDADO) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Somente agendamentos na situação AGENDADO podem ser cancelados");
        }

        Usuario responsavel = usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        "Entre no sistema para continuar."));

        agendamento.cancelar(responsavel, request.motivo());
        agendamentoRepository.saveAndFlush(agendamento);

        log.info("Agendamento cancelado: agendamentoId={} usuarioId={}",
                agendamento.getId(), responsavel.getId());

        return converterParaResponse(agendamento);
    }

    private Mecanico definirMecanicoDoRodizio() {
        ControleRodizioAgendamento controle = controleRodizioRepository
                .buscarParaAtualizar()
                .orElseThrow(() -> new IllegalStateException(
                        "Controle de rodízio não encontrado"));

        List<Mecanico> mecanicosAtivos = mecanicoRepository
                .findByAtivoTrueOrderByOrdemRodizioAscIdAsc();

        if (mecanicosAtivos.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Não há mecânicos ativos para receber o agendamento");
        }

        // A posição do último atendido é lida mesmo que ele tenha sido inativado
        // depois, para que a vez passe ao seguinte na ordem e não volte ao início.
        Integer ordemUltimo = controle.getUltimoMecanicoId() == null
                ? null
                : mecanicoRepository.findById(controle.getUltimoMecanicoId())
                        .map(Mecanico::getOrdemRodizio)
                        .orElse(null);

        Mecanico proximo = mecanicosAtivos.stream()
                .filter(mecanico -> ordemUltimo != null
                        && mecanico.getOrdemRodizio() > ordemUltimo)
                .findFirst()
                .orElse(mecanicosAtivos.get(0));

        controle.registrarUltimoMecanico(proximo.getId());

        return proximo;
    }

    private AgendamentoResponse converterParaResponse(Agendamento agendamento) {
        Veiculo veiculo = agendamento.getVeiculo();
        Cliente cliente = veiculo.getCliente();
        Mecanico mecanico = agendamento.getMecanico();

        return new AgendamentoResponse(
                agendamento.getId(),
                cliente.getId(),
                cliente.getNome(),
                cliente.getTelefone(),
                veiculo.getId(),
                veiculo.getTipo(),
                veiculo.getMarca(),
                veiculo.getModelo(),
                veiculo.getCor(),
                veiculo.getPlaca(),
                mecanico.getId(),
                mecanico.getNome(),
                agendamento.getDataAgendamento(),
                agendamento.getHoraAgendamento(),
                agendamento.getRelatoCliente(),
                agendamento.getStatus(),
                agendamento.getDataCadastro(),
                agendamento.getCanceladoEm(),
                agendamento.getCanceladoPor() != null
                        ? agendamento.getCanceladoPor().getNome()
                        : null,
                agendamento.getMotivoCancelamento());
    }
}
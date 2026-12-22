
package br.com.eletromotosbh.mecanico;

import br.com.eletromotosbh.agendamento.AgendamentoRepository;
import br.com.eletromotosbh.agendamento.ControleRodizioAgendamentoRepository;
import br.com.eletromotosbh.agendamento.StatusAgendamento;
import br.com.eletromotosbh.mecanico.dto.MecanicoRequest;
import br.com.eletromotosbh.mecanico.dto.MecanicoResponse;
import br.com.eletromotosbh.usuario.Usuario;
import br.com.eletromotosbh.usuario.UsuarioRepository;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class MecanicoService {

    private final MecanicoRepository mecanicoRepository;
    private final UsuarioRepository usuarioRepository;
    private final ControleRodizioAgendamentoRepository controleRodizioRepository;
    private final AgendamentoRepository agendamentoRepository;

    public MecanicoService(
            MecanicoRepository mecanicoRepository,
            UsuarioRepository usuarioRepository,
            ControleRodizioAgendamentoRepository controleRodizioRepository,
            AgendamentoRepository agendamentoRepository) {
        this.mecanicoRepository = mecanicoRepository;
        this.usuarioRepository = usuarioRepository;
        this.controleRodizioRepository = controleRodizioRepository;
        this.agendamentoRepository = agendamentoRepository;
    }

    @Transactional
    public MecanicoResponse cadastrar(MecanicoRequest request) {
        bloquearControleRodizio();

        Mecanico mecanico = new Mecanico(
                request.nome().trim(),
                mecanicoRepository.buscarMaiorOrdemRodizio() + 1);

        Mecanico salvo = mecanicoRepository.save(mecanico);

        return converterParaResponse(salvo);
    }

    @Transactional(readOnly = true)
    public List<MecanicoResponse> listar(boolean somenteAtivos) {
        List<Mecanico> mecanicos;

        if (somenteAtivos) {
            mecanicos = mecanicoRepository
                    .findByAtivoTrueOrderByOrdemRodizioAscIdAsc();
        } else {
            mecanicos = mecanicoRepository.findAll(
                    Sort.by("ordemRodizio", "id"));
        }

        return mecanicos.stream()
                .map(this::converterParaResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public MecanicoResponse buscarPorId(Long id) {
        return converterParaResponse(encontrarMecanico(id));
    }

    @Transactional
    public MecanicoResponse atualizar(Long id, MecanicoRequest request) {
        Mecanico mecanico = encontrarMecanico(id);
        mecanico.atualizarDados(request.nome().trim());

        return converterParaResponse(mecanico);
    }

    /**
     * O bloqueio do controle de rodízio serializa esta operação com o cadastro de
     * agendamentos: nenhum agendamento novo é atribuído ao mecânico entre a
     * contagem dos pendentes e a inativação.
     */
    @Transactional
    public MecanicoResponse alterarStatus(Long id, boolean ativo) {
        bloquearControleRodizio();

        Mecanico mecanico = encontrarMecanico(id);

        if (ativo) {
            mecanico.ativar();
        } else {
            Usuario usuario = usuarioRepository.findByMecanicoId(id)
                    .orElse(null);

            if (usuario != null && usuario.isAtivo()) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Não é possível inativar este mecânico enquanto existir um usuário ativo associado. Inative primeiro o usuário na aba Usuários.");
            }

            long pendentes = agendamentoRepository.countByMecanicoIdAndStatus(
                    id, StatusAgendamento.AGENDADO);

            if (pendentes > 0) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        pendentes == 1
                                ? "Não é possível inativar este mecânico: existe 1 agendamento pendente atribuído a ele. Receba ou cancele esse agendamento antes de inativar."
                                : "Não é possível inativar este mecânico: existem " + pendentes
                                        + " agendamentos pendentes atribuídos a ele. Receba ou cancele esses agendamentos antes de inativar.");
            }

            mecanico.inativar();
        }

        return converterParaResponse(mecanico);
    }

    private void bloquearControleRodizio() {
        controleRodizioRepository.buscarParaAtualizar()
                .orElseThrow(() -> new IllegalStateException(
                        "Controle de rodízio não encontrado"));
    }

    private Mecanico encontrarMecanico(Long id) {
        return mecanicoRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Mecânico não encontrado"));
    }

    private MecanicoResponse converterParaResponse(Mecanico mecanico) {
        return new MecanicoResponse(
                mecanico.getId(),
                mecanico.getNome(),
                mecanico.isAtivo(),
                mecanico.getDataCadastro());
    }
}

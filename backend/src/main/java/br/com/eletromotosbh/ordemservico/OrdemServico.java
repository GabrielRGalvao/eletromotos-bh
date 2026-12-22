
package br.com.eletromotosbh.ordemservico;

import br.com.eletromotosbh.agendamento.Agendamento;
import br.com.eletromotosbh.mecanico.Mecanico;
import br.com.eletromotosbh.usuario.Usuario;
import br.com.eletromotosbh.veiculo.Veiculo;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "ordens_servico")
public class OrdemServico {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "agendamento_id", nullable = false, unique = true)
    private Agendamento agendamento;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "veiculo_id", nullable = false)
    private Veiculo veiculo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mecanico_id", nullable = false)
    private Mecanico mecanico;

    @Column(name = "relato_cliente", nullable = false, columnDefinition = "TEXT")
    private String relatoCliente;

    @Column(name = "carregador_recebido", nullable = false)
    private boolean carregadorRecebido;

    @Column(name = "acessorios_recebidos", nullable = false, columnDefinition = "TEXT")
    private String acessoriosRecebidos;

    @Column(name = "observacoes_recebimento", columnDefinition = "TEXT")
    private String observacoesRecebimento;

    @Column(columnDefinition = "TEXT")
    private String diagnostico;

    @Column(name = "descricao_orcamento", columnDefinition = "TEXT")
    private String descricaoOrcamento;

    @Column(name = "valor_orcamento", precision = 12, scale = 2)
    private BigDecimal valorOrcamento;

    @Column(name = "orcamento_enviado_em")
    private Instant orcamentoEnviadoEm;

    @Column(name = "decisao_orcamento_em")
    private Instant decisaoOrcamentoEm;

    @Column(name = "observacao_decisao", columnDefinition = "TEXT")
    private String observacaoDecisao;

    /** Decisão do cliente sobre o orçamento; nulo enquanto não houver decisão. */
    @Column(name = "orcamento_aprovado")
    private Boolean orcamentoAprovado;

    @Column(name = "execucao_iniciada_em")
    private Instant execucaoIniciadaEm;

    @Column(name = "concluido_em")
    private Instant concluidoEm;

    @Column(name = "observacoes_conclusao", columnDefinition = "TEXT")
    private String observacoesConclusao;

    @Column(name = "video_entrada_chave", unique = true, length = 255)
    private String videoEntradaChave;

    @Column(name = "video_entrada_tipo", length = 50)
    private String videoEntradaTipo;

    @Column(name = "video_entrada_tamanho")
    private Long videoEntradaTamanho;

    @Column(name = "video_entrada_em")
    private Instant videoEntradaEm;

    @Column(name = "video_saida_chave", unique = true, length = 255)
    private String videoSaidaChave;

    @Column(name = "video_saida_tipo", length = 50)
    private String videoSaidaTipo;

    @Column(name = "video_saida_tamanho")
    private Long videoSaidaTamanho;

    @Column(name = "video_saida_em")
    private Instant videoSaidaEm;

    @Column(name = "entregue_em")
    private Instant entregueEm;

    @Column(name = "entregue_por", length = 150)
    private String entreguePor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private StatusOrdemServico status = StatusOrdemServico.EM_DIAGNOSTICO;

    @Column(name = "recebido_em", nullable = false, updatable = false)
    private Instant recebidoEm;

    // Autoria de cada etapa: usuário autenticado que a registrou. Nulo apenas em
    // ordens anteriores ao controle de autoria. Os vídeos de entrada e de saída
    // pertencem ao recebimento e à entrega, respectivamente.

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recebido_por_usuario_id", updatable = false)
    private Usuario recebidoPor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "orcamento_registrado_por_usuario_id")
    private Usuario orcamentoRegistradoPor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decisao_registrada_por_usuario_id")
    private Usuario decisaoRegistradaPor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "execucao_iniciada_por_usuario_id")
    private Usuario execucaoIniciadaPor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "concluido_por_usuario_id")
    private Usuario concluidoPor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "entrega_registrada_por_usuario_id")
    private Usuario entregaRegistradaPor;

    protected OrdemServico() {
    }

    public OrdemServico(
            Agendamento agendamento,
            boolean carregadorRecebido,
            String acessoriosRecebidos,
            String observacoesRecebimento,
            String videoEntradaChave,
            String videoEntradaTipo,
            Long videoEntradaTamanho,
            Usuario recebidoPor) {
        this.recebidoPor = exigirResponsavel(recebidoPor);
        this.agendamento = agendamento;
        this.veiculo = agendamento.getVeiculo();
        this.mecanico = agendamento.getMecanico();
        this.relatoCliente = agendamento.getRelatoCliente();
        this.carregadorRecebido = carregadorRecebido;
        this.acessoriosRecebidos = acessoriosRecebidos;
        this.observacoesRecebimento = observacoesRecebimento;
        this.videoEntradaChave = videoEntradaChave;
        this.videoEntradaTipo = videoEntradaTipo;
        this.videoEntradaTamanho = videoEntradaTamanho;

        if (videoEntradaChave != null) {
            this.videoEntradaEm = Instant.now();
        }
    }

    @PrePersist
    private void definirRecebimento() {
        if (recebidoEm == null) {
            recebidoEm = Instant.now();
        }
    }

    public void registrarDiagnostico(
            String diagnostico,
            String descricaoOrcamento,
            BigDecimal valorOrcamento,
            Usuario responsavel) {
        exigirStatus(StatusOrdemServico.EM_DIAGNOSTICO,
                "Somente ordens em diagnóstico podem receber orçamento");

        this.orcamentoRegistradoPor = exigirResponsavel(responsavel);
        this.diagnostico = diagnostico;
        this.descricaoOrcamento = descricaoOrcamento;
        this.valorOrcamento = valorOrcamento;
        this.orcamentoEnviadoEm = Instant.now();
        this.status = StatusOrdemServico.AGUARDANDO_APROVACAO;
    }

    /**
     * Registra a decisão do cliente. Reprovado, o veículo segue direto para
     * devolução, sem passar por execução nem conclusão.
     */
    public void registrarDecisao(
            boolean aprovado,
            String observacao,
            Usuario responsavel) {
        exigirStatus(StatusOrdemServico.AGUARDANDO_APROVACAO,
                "Somente ordens aguardando aprovação podem receber uma decisão");

        this.decisaoRegistradaPor = exigirResponsavel(responsavel);
        this.status = aprovado
                ? StatusOrdemServico.APROVADO
                : StatusOrdemServico.AGUARDANDO_DEVOLUCAO;

        this.orcamentoAprovado = aprovado;
        this.observacaoDecisao = observacao;
        this.decisaoOrcamentoEm = Instant.now();
    }

    public void iniciarExecucao(Usuario responsavel) {
        exigirStatus(StatusOrdemServico.APROVADO,
                "Somente ordens aprovadas podem iniciar a execução");

        this.execucaoIniciadaPor = exigirResponsavel(responsavel);
        this.status = StatusOrdemServico.EM_EXECUCAO;
        this.execucaoIniciadaEm = Instant.now();
    }

    public void concluir(String observacoesConclusao, Usuario responsavel) {
        exigirStatus(StatusOrdemServico.EM_EXECUCAO,
                "Somente ordens em execução podem ser concluídas");

        this.concluidoPor = exigirResponsavel(responsavel);
        this.status = StatusOrdemServico.CONCLUIDO;
        this.observacoesConclusao = observacoesConclusao;
        this.concluidoEm = Instant.now();
    }

    public void registrarEntrega(
            String videoSaidaChave,
            String videoSaidaTipo,
            Long videoSaidaTamanho,
            String entreguePor,
            Usuario responsavel) {

        if (!podeSerEntregue()) {
            throw new IllegalStateException(
                    "Somente ordens concluídas ou aguardando devolução podem ser entregues");
        }

        if (entreguePor == null || entreguePor.isBlank()) {
            throw new IllegalArgumentException(
                    "O responsável pela entrega é obrigatório");
        }

        if (videoSaidaChave != null) {
            if (videoSaidaTipo == null
                    || videoSaidaTamanho == null
                    || videoSaidaTamanho <= 0) {
                throw new IllegalArgumentException(
                        "Os dados do vídeo de saída são inválidos");
            }

            this.videoSaidaChave = videoSaidaChave;
            this.videoSaidaTipo = videoSaidaTipo;
            this.videoSaidaTamanho = videoSaidaTamanho;
            this.videoSaidaEm = Instant.now();
        }

        this.entregaRegistradaPor = exigirResponsavel(responsavel);
        this.entreguePor = entreguePor.trim();
        this.entregueEm = Instant.now();
        this.status = StatusOrdemServico.ENTREGUE;
    }

    /** Concluída (orçamento aprovado) ou aguardando devolução (orçamento reprovado). */
    public boolean podeSerEntregue() {
        return status == StatusOrdemServico.CONCLUIDO
                || status == StatusOrdemServico.AGUARDANDO_DEVOLUCAO;
    }

    private static Usuario exigirResponsavel(Usuario responsavel) {
        if (responsavel == null) {
            throw new IllegalArgumentException(
                    "Toda etapa da ordem de serviço exige o usuário responsável");
        }

        return responsavel;
    }

    private void exigirStatus(StatusOrdemServico esperado, String mensagem) {
        if (status != esperado) {
            throw new IllegalStateException(mensagem);
        }
    }

    public Long getId() {
        return id;
    }

    public Usuario getRecebidoPor() {
        return recebidoPor;
    }

    public Usuario getOrcamentoRegistradoPor() {
        return orcamentoRegistradoPor;
    }

    public Usuario getDecisaoRegistradaPor() {
        return decisaoRegistradaPor;
    }

    public Usuario getExecucaoIniciadaPor() {
        return execucaoIniciadaPor;
    }

    public Usuario getConcluidoPor() {
        return concluidoPor;
    }

    public Usuario getEntregaRegistradaPor() {
        return entregaRegistradaPor;
    }

    public Boolean getOrcamentoAprovado() {
        return orcamentoAprovado;
    }

    public Agendamento getAgendamento() {
        return agendamento;
    }

    public Veiculo getVeiculo() {
        return veiculo;
    }

    public Mecanico getMecanico() {
        return mecanico;
    }

    public String getRelatoCliente() {
        return relatoCliente;
    }

    public boolean isCarregadorRecebido() {
        return carregadorRecebido;
    }

    public String getAcessoriosRecebidos() {
        return acessoriosRecebidos;
    }

    public String getObservacoesRecebimento() {
        return observacoesRecebimento;
    }

    public String getDiagnostico() {
        return diagnostico;
    }

    public String getDescricaoOrcamento() {
        return descricaoOrcamento;
    }

    public BigDecimal getValorOrcamento() {
        return valorOrcamento;
    }

    public Instant getOrcamentoEnviadoEm() {
        return orcamentoEnviadoEm;
    }

    public Instant getDecisaoOrcamentoEm() {
        return decisaoOrcamentoEm;
    }

    public String getObservacaoDecisao() {
        return observacaoDecisao;
    }

    public String getVideoEntradaChave() {
        return videoEntradaChave;
    }

    public String getVideoEntradaTipo() {
        return videoEntradaTipo;
    }

    public Long getVideoEntradaTamanho() {
        return videoEntradaTamanho;
    }

    public Instant getVideoEntradaEm() {
        return videoEntradaEm;
    }

    public String getVideoSaidaChave() {
        return videoSaidaChave;
    }

    public String getVideoSaidaTipo() {
        return videoSaidaTipo;
    }

    public Long getVideoSaidaTamanho() {
        return videoSaidaTamanho;
    }

    public Instant getVideoSaidaEm() {
        return videoSaidaEm;
    }

    public Instant getEntregueEm() {
        return entregueEm;
    }

    public String getEntreguePor() {
        return entreguePor;
    }

    public String getVideoChave() {
        return videoEntradaChave;
    }

    public String getVideoTipo() {
        return videoEntradaTipo;
    }

    public long getVideoTamanho() {
        return videoEntradaTamanho == null ? 0L : videoEntradaTamanho;
    }

    public StatusOrdemServico getStatus() {
        return status;
    }

    public Instant getRecebidoEm() {
        return recebidoEm;
    }

    public Instant getExecucaoIniciadaEm() {
        return execucaoIniciadaEm;
    }

    public Instant getConcluidoEm() {
        return concluidoEm;
    }

    public String getObservacoesConclusao() {
        return observacoesConclusao;
    }
}

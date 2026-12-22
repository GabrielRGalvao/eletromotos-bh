
package br.com.eletromotosbh.ordemservico.dto;

import br.com.eletromotosbh.ordemservico.StatusOrdemServico;

import java.math.BigDecimal;
import java.time.Instant;

public record OrdemServicoResponse(
                Long id,
                Long agendamentoId,
                Long clienteId,
                String clienteNome,
                String clienteTelefone,
                Long veiculoId,
                String veiculoMarca,
                String veiculoModelo,
                Long mecanicoId,
                String mecanicoNome,
                String relatoCliente,
                boolean carregadorRecebido,
                String acessoriosRecebidos,
                String observacoesRecebimento,
                String diagnostico,
                String descricaoOrcamento,
                BigDecimal valorOrcamento,
                Instant orcamentoEnviadoEm,
                Instant decisaoOrcamentoEm,
                String observacaoDecisao,
                Instant execucaoIniciadaEm,
                Instant concluidoEm,
                String observacoesConclusao,
                StatusOrdemServico status,
                Instant recebidoEm,
                String videoUrl,
                long videoTamanho,
                String videoEntradaUrl,
                Instant videoEntradaEm,
                String videoSaidaUrl,
                Long videoSaidaTamanho,
                Instant videoSaidaEm,
                Instant entregueEm,
                String entreguePor,
                Boolean orcamentoAprovado,
                Autoria autoria) {

        /**
         * Nome do usuário que registrou cada etapa; nulo quando a etapa ainda não
         * ocorreu ou é anterior ao controle de autoria. O vídeo de entrada é
         * enviado no recebimento e o de saída na entrega.
         */
        public record Autoria(
                        String recebimento,
                        String orcamento,
                        String decisao,
                        String inicioExecucao,
                        String conclusao,
                        String entrega) {
        }

        public OrdemServicoResponse(
                        Long id,
                        Long agendamentoId,
                        Long clienteId,
                        String clienteNome,
                        String clienteTelefone,
                        Long veiculoId,
                        String veiculoMarca,
                        String veiculoModelo,
                        Long mecanicoId,
                        String mecanicoNome,
                        String relatoCliente,
                        boolean carregadorRecebido,
                        String acessoriosRecebidos,
                        String observacoesRecebimento,
                        String diagnostico,
                        String descricaoOrcamento,
                        BigDecimal valorOrcamento,
                        Instant orcamentoEnviadoEm,
                        Instant decisaoOrcamentoEm,
                        String observacaoDecisao,
                        Instant execucaoIniciadaEm,
                        Instant concluidoEm,
                        String observacoesConclusao,
                        StatusOrdemServico status,
                        Instant recebidoEm,
                        String videoUrl,
                        long videoTamanho) {
                this(
                                id,
                                agendamentoId,
                                clienteId,
                                clienteNome,
                                clienteTelefone,
                                veiculoId,
                                veiculoMarca,
                                veiculoModelo,
                                mecanicoId,
                                mecanicoNome,
                                relatoCliente,
                                carregadorRecebido,
                                acessoriosRecebidos,
                                observacoesRecebimento,
                                diagnostico,
                                descricaoOrcamento,
                                valorOrcamento,
                                orcamentoEnviadoEm,
                                decisaoOrcamentoEm,
                                observacaoDecisao,
                                execucaoIniciadaEm,
                                concluidoEm,
                                observacoesConclusao,
                                status,
                                recebidoEm,
                                videoUrl,
                                videoTamanho,
                                videoUrl,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null);
        }
}

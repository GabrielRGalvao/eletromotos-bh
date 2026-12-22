-- Orçamento reprovado deixa de ser um estado final: o veículo passa a aguardar
-- a devolução ao cliente (AGUARDANDO_DEVOLUCAO) e depois fica ENTREGUE.
-- A decisão do orçamento fica registrada em orcamento_aprovado, para que o
-- histórico não dependa mais do status.

ALTER TABLE ordens_servico
    ADD COLUMN orcamento_aprovado BOOLEAN;

UPDATE ordens_servico
SET orcamento_aprovado = CASE
        WHEN status = 'REPROVADO' THEN FALSE
        WHEN status IN ('APROVADO', 'EM_EXECUCAO', 'CONCLUIDO', 'ENTREGUE') THEN TRUE
    END;

ALTER TABLE ordens_servico
    DROP CONSTRAINT ck_ordens_servico_status;

-- A troca de status só é possível depois de remover a restrição antiga.
UPDATE ordens_servico
SET status = 'AGUARDANDO_DEVOLUCAO'
WHERE status = 'REPROVADO';

ALTER TABLE ordens_servico ADD CONSTRAINT ck_ordens_servico_status CHECK (
    status IN (
        'EM_DIAGNOSTICO',
        'AGUARDANDO_APROVACAO',
        'APROVADO',
        'AGUARDANDO_DEVOLUCAO',
        'EM_EXECUCAO',
        'CONCLUIDO',
        'ENTREGUE'
    )
);

-- A decisão do orçamento é coerente com a etapa em que a ordem está.
ALTER TABLE ordens_servico ADD CONSTRAINT ck_ordens_servico_decisao_orcamento CHECK (
    CASE
        WHEN status IN ('EM_DIAGNOSTICO', 'AGUARDANDO_APROVACAO')
            THEN orcamento_aprovado IS NULL
        WHEN status IN ('APROVADO', 'EM_EXECUCAO', 'CONCLUIDO')
            THEN orcamento_aprovado IS TRUE
        WHEN status = 'AGUARDANDO_DEVOLUCAO'
            THEN orcamento_aprovado IS FALSE
        ELSE orcamento_aprovado IS NOT NULL
    END
    AND (orcamento_aprovado IS NULL OR decisao_orcamento_em IS NOT NULL)
);

-- Uma ordem reprovada nunca passa por execução nem conclusão técnica.
ALTER TABLE ordens_servico ADD CONSTRAINT ck_ordens_servico_reprovada_sem_execucao CHECK (
    orcamento_aprovado IS DISTINCT FROM FALSE
    OR (execucao_iniciada_em IS NULL AND concluido_em IS NULL)
);

-- Somente ordens entregues têm entrega registrada, e uma ordem aprovada só é
-- entregue depois de concluída.
ALTER TABLE ordens_servico ADD CONSTRAINT ck_ordens_servico_status_entrega CHECK (
    (status = 'ENTREGUE') = (entregue_em IS NOT NULL)
    AND (status <> 'ENTREGUE' OR orcamento_aprovado IS FALSE OR concluido_em IS NOT NULL)
);

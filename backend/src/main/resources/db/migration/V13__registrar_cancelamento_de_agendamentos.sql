-- Cancelamento de agendamentos: quando, por quem e por qual motivo.

ALTER TABLE agendamentos
    ADD COLUMN cancelado_em TIMESTAMP WITH TIME ZONE,
    ADD COLUMN cancelado_por_usuario_id BIGINT,
    ADD COLUMN motivo_cancelamento TEXT;

ALTER TABLE agendamentos ADD CONSTRAINT fk_agendamentos_cancelado_por
    FOREIGN KEY (cancelado_por_usuario_id) REFERENCES usuarios (id);

-- Todo agendamento cancelado tem data, autor e motivo; os demais não têm nenhum deles.
ALTER TABLE agendamentos ADD CONSTRAINT ck_agendamentos_cancelamento CHECK (
    (
        status = 'CANCELADO'
        AND cancelado_em IS NOT NULL
        AND cancelado_por_usuario_id IS NOT NULL
        AND motivo_cancelamento IS NOT NULL
        AND length(btrim(motivo_cancelamento)) > 0
    )
    OR (
        status <> 'CANCELADO'
        AND cancelado_em IS NULL
        AND cancelado_por_usuario_id IS NULL
        AND motivo_cancelamento IS NULL
    )
);

-- Usado para contar os agendamentos pendentes de um mecânico.
CREATE INDEX idx_agendamentos_mecanico_status
    ON agendamentos (mecanico_id, status);

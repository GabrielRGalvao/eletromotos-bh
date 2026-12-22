-- Autoria das etapas da ordem de serviço.
--
-- Cada etapa já tem sua data/hora (recebido_em, orcamento_enviado_em,
-- decisao_orcamento_em, execucao_iniciada_em, concluido_em, entregue_em); aqui
-- se acrescenta o usuário autenticado que a registrou.
--
-- Os vídeos são enviados dentro das próprias etapas (entrada no recebimento,
-- saída na entrega), por isso sua autoria é a dessas etapas e não é duplicada.
--
-- Ordens anteriores a esta versão ficam sem autor (NULL): não há como saber
-- quem as registrou, e nenhum responsável é inventado.

ALTER TABLE ordens_servico
    ADD COLUMN recebido_por_usuario_id BIGINT,
    ADD COLUMN orcamento_registrado_por_usuario_id BIGINT,
    ADD COLUMN decisao_registrada_por_usuario_id BIGINT,
    ADD COLUMN execucao_iniciada_por_usuario_id BIGINT,
    ADD COLUMN concluido_por_usuario_id BIGINT,
    ADD COLUMN entrega_registrada_por_usuario_id BIGINT;

ALTER TABLE ordens_servico
    ADD CONSTRAINT fk_ordens_servico_recebido_por
        FOREIGN KEY (recebido_por_usuario_id) REFERENCES usuarios (id),
    ADD CONSTRAINT fk_ordens_servico_orcamento_registrado_por
        FOREIGN KEY (orcamento_registrado_por_usuario_id) REFERENCES usuarios (id),
    ADD CONSTRAINT fk_ordens_servico_decisao_registrada_por
        FOREIGN KEY (decisao_registrada_por_usuario_id) REFERENCES usuarios (id),
    ADD CONSTRAINT fk_ordens_servico_execucao_iniciada_por
        FOREIGN KEY (execucao_iniciada_por_usuario_id) REFERENCES usuarios (id),
    ADD CONSTRAINT fk_ordens_servico_concluido_por
        FOREIGN KEY (concluido_por_usuario_id) REFERENCES usuarios (id),
    ADD CONSTRAINT fk_ordens_servico_entrega_registrada_por
        FOREIGN KEY (entrega_registrada_por_usuario_id) REFERENCES usuarios (id);

-- Um autor só existe junto com a data da etapa que ele registrou.
ALTER TABLE ordens_servico ADD CONSTRAINT ck_ordens_servico_autoria_com_data CHECK (
    (orcamento_registrado_por_usuario_id IS NULL OR orcamento_enviado_em IS NOT NULL)
    AND (decisao_registrada_por_usuario_id IS NULL OR decisao_orcamento_em IS NOT NULL)
    AND (execucao_iniciada_por_usuario_id IS NULL OR execucao_iniciada_em IS NOT NULL)
    AND (concluido_por_usuario_id IS NULL OR concluido_em IS NOT NULL)
    AND (entrega_registrada_por_usuario_id IS NULL OR entregue_em IS NOT NULL)
);

-- Histórico protegido no próprio banco, valendo para qualquer perfil e para
-- qualquer acesso que passe por fora da aplicação:
--   * ordens de serviço não podem ser excluídas;
--   * os dados do recebimento não mudam depois de gravados;
--   * os dados de cada etapa, uma vez preenchidos, não podem ser alterados
--     nem apagados (só podem passar de vazio para preenchido).
CREATE FUNCTION proteger_historico_ordem_servico()
    RETURNS trigger
    LANGUAGE plpgsql
AS $$
DECLARE
    imutaveis CONSTANT TEXT[] := ARRAY[
        'agendamento_id', 'veiculo_id', 'mecanico_id', 'relato_cliente',
        'carregador_recebido', 'acessorios_recebidos', 'observacoes_recebimento',
        'recebido_em', 'recebido_por_usuario_id',
        'video_entrada_chave', 'video_entrada_tipo', 'video_entrada_tamanho', 'video_entrada_em'
    ];
    gravados_uma_vez CONSTANT TEXT[] := ARRAY[
        'diagnostico', 'descricao_orcamento', 'valor_orcamento',
        'orcamento_enviado_em', 'orcamento_registrado_por_usuario_id',
        'orcamento_aprovado', 'observacao_decisao',
        'decisao_orcamento_em', 'decisao_registrada_por_usuario_id',
        'execucao_iniciada_em', 'execucao_iniciada_por_usuario_id',
        'observacoes_conclusao', 'concluido_em', 'concluido_por_usuario_id',
        'video_saida_chave', 'video_saida_tipo', 'video_saida_tamanho', 'video_saida_em',
        'entregue_em', 'entregue_por', 'entrega_registrada_por_usuario_id'
    ];
    antigo JSONB;
    novo JSONB;
    coluna TEXT;
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'O histórico das ordens de serviço não pode ser excluído (OS %)', OLD.id
            USING ERRCODE = 'check_violation';
    END IF;

    antigo := to_jsonb(OLD);
    novo := to_jsonb(NEW);

    IF NEW.id IS DISTINCT FROM OLD.id THEN
        RAISE EXCEPTION 'O número da ordem de serviço não pode ser alterado'
            USING ERRCODE = 'check_violation';
    END IF;

    FOREACH coluna IN ARRAY imutaveis LOOP
        IF antigo -> coluna IS DISTINCT FROM novo -> coluna THEN
            RAISE EXCEPTION 'O campo % da OS % não pode ser alterado', coluna, OLD.id
                USING ERRCODE = 'check_violation';
        END IF;
    END LOOP;

    FOREACH coluna IN ARRAY gravados_uma_vez LOOP
        IF antigo -> coluna <> 'null'::jsonb
                AND antigo -> coluna IS DISTINCT FROM novo -> coluna THEN
            RAISE EXCEPTION 'O campo % da OS % já foi registrado e não pode ser alterado', coluna, OLD.id
                USING ERRCODE = 'check_violation';
        END IF;
    END LOOP;

    RETURN NEW;
END;
$$;

CREATE TRIGGER tg_ordens_servico_proteger_historico
    BEFORE UPDATE OR DELETE ON ordens_servico
    FOR EACH ROW
    EXECUTE FUNCTION proteger_historico_ordem_servico();

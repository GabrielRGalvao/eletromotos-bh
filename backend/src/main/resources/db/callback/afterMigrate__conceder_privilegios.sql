-- Callback do Flyway executado após cada migração, ativo apenas no perfil prod
-- (spring.flyway.locations em application-prod.properties). Roda com o usuário
-- do Flyway (migracao), dono das tabelas, e reaplica os privilégios do papel
-- aplicacao, inclusive para tabelas criadas por migrations futuras.
--
-- aplicacao não recebe CREATE, ALTER, DROP, TRUNCATE nem TRIGGER: não pode
-- alterar a estrutura nem desativar o trigger que protege o histórico das OS.
-- DELETE é concedido apenas onde a aplicação exclui registros (clientes e
-- veículos sem histórico). Uma nova exclusão na aplicação exige incluí-la aqui.
--
-- Sem o papel aplicacao (homologação local e testes), nada é feito.

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'aplicacao') THEN
        RAISE NOTICE 'Papel aplicacao inexistente: privilégios não alterados.';
        RETURN;
    END IF;

    GRANT USAGE ON SCHEMA public TO aplicacao;

    GRANT SELECT, INSERT, UPDATE ON ALL TABLES IN SCHEMA public TO aplicacao;
    GRANT DELETE ON TABLE clientes, veiculos TO aplicacao;
    GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO aplicacao;

    -- O histórico de migrations é exclusivo do Flyway.
    REVOKE ALL ON TABLE flyway_schema_history FROM aplicacao;
END
$$;

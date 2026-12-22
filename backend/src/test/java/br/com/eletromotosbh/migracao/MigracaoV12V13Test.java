package br.com.eletromotosbh.migracao;

import br.com.eletromotosbh.IntegracaoTest;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Aplica V12 e V13 sobre dados criados na V11, com o mesmo formato dos dados
 * existentes. Cada teste usa um schema próprio no PostgreSQL descartável dos
 * testes; nenhum banco real é acessado.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MigracaoV12V13Test extends IntegracaoTest {

    @Autowired
    private DataSource dataSource;

    private JdbcTemplate jdbc;
    private String schema;

    private Flyway flyway(String alvo) {
        return Flyway.configure()
                .dataSource(dataSource)
                .schemas(schema)
                .createSchemas(true)
                .locations("classpath:db/migration")
                .target(alvo)
                .load();
    }

    private void prepararSchemaNaV11() {
        schema = "migracao_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        jdbc = new JdbcTemplate(dataSource);
        flyway("11").migrate();
    }

    @AfterEach
    void removerSchema() {
        if (schema != null) {
            jdbc.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }

    private long inserir(String sql, Object... parametros) {
        return jdbc.queryForObject(sql.replace("{s}", schema) + " RETURNING id", Long.class, parametros);
    }

    /** Cria agendamento + OS no formato da V11 e devolve o id da OS. */
    private long criarOrdem(String status, String sqlEtapas) {
        long cliente = inserir("INSERT INTO {s}.clientes (nome, telefone) VALUES ('Cliente', '31999990000')");
        long veiculo = inserir("INSERT INTO {s}.veiculos (cliente_id, tipo, marca, modelo, cor) "
                + "VALUES (?, 'Scooter', 'Marca', 'Modelo', 'Preta')", cliente);
        Long mecanico = jdbc.queryForObject("SELECT min(id) FROM " + schema + ".mecanicos", Long.class);
        long agendamento = inserir("INSERT INTO {s}.agendamentos "
                + "(veiculo_id, mecanico_id, data_agendamento, hora_agendamento, relato_cliente, status) "
                + "VALUES (?, ?, CURRENT_DATE, '09:00', 'Relato', 'RECEBIDO')", veiculo, mecanico);
        long ordem = inserir("INSERT INTO {s}.ordens_servico "
                + "(agendamento_id, veiculo_id, mecanico_id, relato_cliente, carregador_recebido, acessorios_recebidos) "
                + "VALUES (?, ?, ?, 'Relato', true, 'Nenhum')", agendamento, veiculo, mecanico);

        jdbc.update("UPDATE " + schema + ".ordens_servico SET status = ?" + sqlEtapas + " WHERE id = ?", status, ordem);
        return ordem;
    }

    private static final String ORCADA = ", diagnostico = 'D', descricao_orcamento = 'O', valor_orcamento = 100, "
            + "orcamento_enviado_em = now()";
    private static final String DECIDIDA = ORCADA + ", decisao_orcamento_em = now(), observacao_decisao = 'Cliente decidiu'";
    private static final String CONCLUIDA = DECIDIDA + ", execucao_iniciada_em = now(), concluido_em = now()";
    private static final String ENTREGUE = CONCLUIDA + ", entregue_em = now(), entregue_por = 'Balcão'";

    private Map<String, Object> ordem(long id) {
        return jdbc.queryForMap("SELECT status, orcamento_aprovado, decisao_orcamento_em, observacao_decisao, "
                + "execucao_iniciada_em, concluido_em FROM " + schema + ".ordens_servico WHERE id = ?", id);
    }

    private void prepararMecanico() {
        inserir("INSERT INTO {s}.mecanicos (nome, ordem_rodizio) VALUES ('Edson', 1)");
    }

    @Test
    void v12ConverteReprovadaParaAguardandoDevolucaoEPreservaOHistorico() {
        prepararSchemaNaV11();
        prepararMecanico();

        long diagnostico = criarOrdem("EM_DIAGNOSTICO", "");
        long aguardando = criarOrdem("AGUARDANDO_APROVACAO", ORCADA);
        long reprovada = criarOrdem("REPROVADO", DECIDIDA);
        long concluida = criarOrdem("CONCLUIDO", CONCLUIDA);
        long entregue = criarOrdem("ENTREGUE", ENTREGUE);

        flyway("13").migrate();

        Map<String, Object> convertida = ordem(reprovada);
        assertThat(convertida.get("status")).isEqualTo("AGUARDANDO_DEVOLUCAO");
        assertThat(convertida.get("orcamento_aprovado")).isEqualTo(false);
        assertThat(convertida.get("decisao_orcamento_em")).isNotNull();
        assertThat(convertida.get("observacao_decisao")).isEqualTo("Cliente decidiu");
        assertThat(convertida.get("execucao_iniciada_em")).isNull();

        assertThat(ordem(diagnostico)).containsEntry("status", "EM_DIAGNOSTICO").containsEntry("orcamento_aprovado", null);
        assertThat(ordem(aguardando)).containsEntry("status", "AGUARDANDO_APROVACAO").containsEntry("orcamento_aprovado", null);
        assertThat(ordem(concluida)).containsEntry("status", "CONCLUIDO").containsEntry("orcamento_aprovado", true);
        assertThat(ordem(entregue)).containsEntry("status", "ENTREGUE").containsEntry("orcamento_aprovado", true);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + schema + ".ordens_servico WHERE status = 'REPROVADO'",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT max(version::int) FROM " + schema + ".flyway_schema_history "
                + "WHERE success", Integer.class)).isEqualTo(13);
    }

    @Test
    void v13PreservaAgendamentosExistentesSemDadosDeCancelamento() {
        prepararSchemaNaV11();
        prepararMecanico();
        criarOrdem("CONCLUIDO", CONCLUIDA);
        long cliente = inserir("INSERT INTO {s}.clientes (nome, telefone) VALUES ('Cliente', '31999990000')");
        long veiculo = inserir("INSERT INTO {s}.veiculos (cliente_id, tipo, marca, modelo, cor) "
                + "VALUES (?, 'Scooter', 'Marca', 'Modelo', 'Preta')", cliente);
        inserir("INSERT INTO {s}.agendamentos (veiculo_id, mecanico_id, data_agendamento, hora_agendamento, relato_cliente) "
                + "VALUES (?, (SELECT min(id) FROM {s}.mecanicos), CURRENT_DATE, '10:00', 'Relato')".replace("{s}", schema),
                veiculo);

        flyway("latest").migrate();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + schema + ".agendamentos "
                + "WHERE cancelado_em IS NULL AND cancelado_por_usuario_id IS NULL AND motivo_cancelamento IS NULL",
                Integer.class)).isEqualTo(2);
    }

    @Test
    void v12FalhaSemAlterarNadaSeUmaReprovadaTiverExecucao() {
        prepararSchemaNaV11();
        prepararMecanico();
        long inconsistente = criarOrdem("REPROVADO", DECIDIDA + ", execucao_iniciada_em = now()");

        assertThatThrownBy(() -> flyway("latest").migrate()).isInstanceOf(FlywayException.class);

        // A migration é transacional: nada fica pela metade.
        assertThat(jdbc.queryForObject("SELECT status FROM " + schema + ".ordens_servico WHERE id = ?",
                String.class, inconsistente)).isEqualTo("REPROVADO");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM information_schema.columns WHERE table_schema = ? "
                + "AND table_name = 'ordens_servico' AND column_name = 'orcamento_aprovado'", Integer.class, schema))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT max(version::int) FROM " + schema + ".flyway_schema_history "
                + "WHERE success", Integer.class)).isEqualTo(11);
    }

    @Test
    void v14PreservaOrdensAntigasSemInventarAutoresEProtegeOHistorico() {
        prepararSchemaNaV11();
        prepararMecanico();
        long concluida = criarOrdem("CONCLUIDO", CONCLUIDA);
        long entregue = criarOrdem("ENTREGUE", ENTREGUE);
        Map<String, Object> antes = jdbc.queryForMap("SELECT * FROM " + schema + ".ordens_servico WHERE id = ?", entregue);

        flyway("latest").migrate();

        String tabela = schema + ".ordens_servico";
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + tabela + " WHERE recebido_por_usuario_id IS NOT NULL "
                + "OR orcamento_registrado_por_usuario_id IS NOT NULL OR decisao_registrada_por_usuario_id IS NOT NULL "
                + "OR execucao_iniciada_por_usuario_id IS NOT NULL OR concluido_por_usuario_id IS NOT NULL "
                + "OR entrega_registrada_por_usuario_id IS NOT NULL", Integer.class)).isZero();

        Map<String, Object> depois = jdbc.queryForMap("SELECT * FROM " + tabela + " WHERE id = ?", entregue);
        antes.forEach((coluna, valor) -> {
            if (!"orcamento_aprovado".equals(coluna)) {
                assertThat(depois.get(coluna)).as(coluna).isEqualTo(valor);
            }
        });

        // Uma ordem antiga continua seu fluxo; só a nova etapa ganha autor.
        long usuario = inserir("INSERT INTO {s}.usuarios (nome, email, senha_hash, perfil) "
                + "VALUES ('Balcão', 'balcao@teste.local', 'x', 'ATENDIMENTO')");
        assertThat(jdbc.update("UPDATE " + tabela + " SET status = 'ENTREGUE', entregue_em = now(), "
                + "entregue_por = 'Balcão', entrega_registrada_por_usuario_id = ? WHERE id = ?", usuario, concluida))
                .isEqualTo(1);

        // Histórico já gravado não muda nem é excluído.
        assertThatThrownBy(() -> jdbc.update("UPDATE " + tabela + " SET entregue_por = 'Outro' WHERE id = ?", entregue))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("entregue_por");
        assertThatThrownBy(() -> jdbc.update("UPDATE " + tabela + " SET recebido_por_usuario_id = ? WHERE id = ?",
                usuario, entregue))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM " + tabela + " WHERE id = ?", entregue))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("não pode ser excluído");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + tabela, Integer.class)).isEqualTo(2);
    }

    @Test
    void restricoesRecusamEstadosQueEnganamOFluxo() {
        prepararSchemaNaV11();
        prepararMecanico();
        long reprovada = criarOrdem("REPROVADO", DECIDIDA);
        long emDiagnostico = criarOrdem("EM_DIAGNOSTICO", "");
        flyway("latest").migrate();

        String tabela = schema + ".ordens_servico";

        // Status antigo não é mais aceito.
        assertThatThrownBy(() -> jdbc.update("UPDATE " + tabela + " SET status = 'REPROVADO' WHERE id = ?", reprovada))
                .isInstanceOf(DataIntegrityViolationException.class);
        // Ordem reprovada não pode ir para execução.
        assertThatThrownBy(() -> jdbc.update("UPDATE " + tabela
                + " SET status = 'EM_EXECUCAO', execucao_iniciada_em = now() WHERE id = ?", reprovada))
                .isInstanceOf(DataIntegrityViolationException.class);
        // Aguardar devolução exige orçamento reprovado.
        assertThatThrownBy(() -> jdbc.update("UPDATE " + tabela
                + " SET status = 'AGUARDANDO_DEVOLUCAO' WHERE id = ?", emDiagnostico))
                .isInstanceOf(DataIntegrityViolationException.class);
        // Entregue sem registro de entrega.
        assertThatThrownBy(() -> jdbc.update("UPDATE " + tabela + " SET status = 'ENTREGUE' WHERE id = ?", reprovada))
                .isInstanceOf(DataIntegrityViolationException.class);
        // Ordem aprovada entregue sem conclusão técnica.
        assertThatThrownBy(() -> jdbc.update("UPDATE " + tabela + " SET status = 'ENTREGUE', orcamento_aprovado = true, "
                + "entregue_em = now(), entregue_por = 'X' WHERE id = ?", reprovada))
                .isInstanceOf(DataIntegrityViolationException.class);
        // Devolução da reprovada é aceita.
        assertThat(jdbc.update("UPDATE " + tabela + " SET status = 'ENTREGUE', entregue_em = now(), "
                + "entregue_por = 'Balcão' WHERE id = ?", reprovada)).isEqualTo(1);

        // Cancelamento sem autor e motivo é recusado.
        String agendamentos = schema + ".agendamentos";
        assertThatThrownBy(() -> jdbc.update("UPDATE " + agendamentos
                + " SET status = 'CANCELADO', cancelado_em = now() WHERE id = (SELECT min(id) FROM " + agendamentos + ")"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}

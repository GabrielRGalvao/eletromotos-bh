package br.com.eletromotosbh.auth;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class ProtecaoLoginTest {

    /** Relógio ajustável para simular a passagem do tempo. */
    private static final class RelogioManual extends Clock {
        private Instant agora = Instant.parse("2026-01-01T12:00:00Z");

        void avancar(Duration duracao) {
            agora = agora.plus(duracao);
        }

        @Override
        public Instant instant() {
            return agora;
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zona) {
            return this;
        }
    }

    private final RelogioManual relogio = new RelogioManual();
    private final ProtecaoLogin protecao = new ProtecaoLogin(relogio);

    @Test
    void bloqueiaOEmailNaQuintaFalhaELiberaApos15Minutos() {
        for (int i = 0; i < 4; i++) {
            protecao.registrarFalha("a@x.com", "1.1.1.1");
        }
        assertThat(protecao.tempoDeBloqueio("a@x.com", "1.1.1.1")).isZero();

        protecao.registrarFalha("a@x.com", "1.1.1.1");
        assertThat(protecao.tempoDeBloqueio("a@x.com", "1.1.1.1")).isEqualTo(Duration.ofMinutes(15));

        relogio.avancar(Duration.ofMinutes(14));
        assertThat(protecao.tempoDeBloqueio("a@x.com", "1.1.1.1")).isPositive();

        relogio.avancar(Duration.ofMinutes(1));
        assertThat(protecao.tempoDeBloqueio("a@x.com", "1.1.1.1")).isZero();
    }

    @Test
    void falhasAntigasExpiramForaDaJanela() {
        for (int i = 0; i < 4; i++) {
            protecao.registrarFalha("a@x.com", "1.1.1.1");
        }

        relogio.avancar(Duration.ofMinutes(16));
        protecao.registrarFalha("a@x.com", "1.1.1.1");

        assertThat(protecao.tempoDeBloqueio("a@x.com", "1.1.1.1")).isZero();
    }

    @Test
    void sucessoZeraOContadorDoEmail() {
        for (int i = 0; i < 4; i++) {
            protecao.registrarFalha("a@x.com", "1.1.1.1");
        }

        protecao.registrarSucesso("a@x.com");
        protecao.registrarFalha("a@x.com", "1.1.1.1");

        assertThat(protecao.tempoDeBloqueio("a@x.com", "2.2.2.2")).isZero();
    }

    @Test
    void bloqueiaOIpQueTentaMuitosEmailsDiferentes() {
        for (int i = 0; i < ProtecaoLogin.MAXIMO_FALHAS_POR_IP; i++) {
            protecao.registrarFalha("usuario" + i + "@x.com", "9.9.9.9");
        }

        assertThat(protecao.tempoDeBloqueio("outro@x.com", "9.9.9.9")).isPositive();
        assertThat(protecao.tempoDeBloqueio("outro@x.com", "8.8.8.8")).isZero();
    }
}

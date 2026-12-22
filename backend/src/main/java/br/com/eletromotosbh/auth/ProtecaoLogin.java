package br.com.eletromotosbh.auth;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limita tentativas de login contra força bruta.
 *
 * Regras: 5 falhas para o mesmo e-mail ou 20 falhas vindas do mesmo IP dentro
 * de 15 minutos bloqueiam novas tentativas por 15 minutos. Um login bem-sucedido
 * zera o contador do e-mail. O controle fica em memória: reiniciar a aplicação
 * zera os contadores (aceitável para uma única instância).
 */
@Component
public class ProtecaoLogin {

    static final int MAXIMO_FALHAS_POR_EMAIL = 5;
    static final int MAXIMO_FALHAS_POR_IP = 20;
    static final Duration JANELA = Duration.ofMinutes(15);

    /** Acima deste tamanho, entradas vencidas são descartadas para limitar o uso de memória. */
    private static final int LIMITE_ENTRADAS = 10_000;

    private final Map<String, Registro> falhasPorEmail = new ConcurrentHashMap<>();
    private final Map<String, Registro> falhasPorIp = new ConcurrentHashMap<>();
    private final Clock relogio;

    public ProtecaoLogin() {
        this(Clock.systemUTC());
    }

    ProtecaoLogin(Clock relogio) {
        this.relogio = relogio;
    }

    /** Tempo restante de bloqueio, ou {@link Duration#ZERO} se a tentativa é permitida. */
    public Duration tempoDeBloqueio(String email, String ip) {
        Instant agora = relogio.instant();

        Duration porEmail = restante(falhasPorEmail.get(email), MAXIMO_FALHAS_POR_EMAIL, agora);
        Duration porIp = restante(falhasPorIp.get(ip), MAXIMO_FALHAS_POR_IP, agora);

        return porEmail.compareTo(porIp) >= 0 ? porEmail : porIp;
    }

    public void registrarFalha(String email, String ip) {
        Instant agora = relogio.instant();

        incrementar(falhasPorEmail, email, MAXIMO_FALHAS_POR_EMAIL, agora);
        incrementar(falhasPorIp, ip, MAXIMO_FALHAS_POR_IP, agora);
    }

    public void registrarSucesso(String email) {
        falhasPorEmail.remove(email);
    }

    private Duration restante(Registro registro, int maximo, Instant agora) {
        if (registro == null || registro.falhas() < maximo) {
            return Duration.ZERO;
        }

        Instant fim = registro.inicio().plus(JANELA);

        return agora.isBefore(fim) ? Duration.between(agora, fim) : Duration.ZERO;
    }

    private void incrementar(Map<String, Registro> mapa, String chave, int maximo, Instant agora) {
        if (mapa.size() > LIMITE_ENTRADAS) {
            mapa.values().removeIf(registro -> registro.vencido(agora));
        }

        mapa.compute(chave, (ignorada, atual) -> {
            if (atual == null || atual.vencido(agora)) {
                return new Registro(agora, 1);
            }

            // Ao atingir o limite, o bloqueio passa a contar a partir desta falha.
            int falhas = atual.falhas() + 1;
            return new Registro(falhas >= maximo ? agora : atual.inicio(), falhas);
        });
    }

    private record Registro(Instant inicio, int falhas) {

        boolean vencido(Instant agora) {
            return !agora.isBefore(inicio.plus(JANELA));
        }
    }
}

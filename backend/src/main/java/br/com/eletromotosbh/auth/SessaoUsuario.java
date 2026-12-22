package br.com.eletromotosbh.auth;

import br.com.eletromotosbh.usuario.Usuario;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Vincula a sessão HTTP ao usuário pelo ID (imutável) e por uma impressão da
 * credencial. Se a senha for trocada, a impressão deixa de conferir e as
 * sessões anteriores são encerradas pelo {@link UsuarioAtivoFilter}.
 *
 * A impressão é um SHA-256 do hash BCrypt: não permite recuperar a senha e
 * fica apenas no servidor (atributo de sessão), nunca é enviada ao navegador.
 */
public final class SessaoUsuario {

    static final String ATRIBUTO_USUARIO_ID = "eletromotos.usuarioId";
    static final String ATRIBUTO_CREDENCIAL = "eletromotos.credencial";

    private SessaoUsuario() {
    }

    public static void vincular(HttpSession sessao, Usuario usuario) {
        sessao.setAttribute(ATRIBUTO_USUARIO_ID, usuario.getId());
        sessao.setAttribute(ATRIBUTO_CREDENCIAL, impressao(usuario.getSenhaHash()));
    }

    public static Long usuarioId(HttpSession sessao) {
        return sessao == null ? null : (Long) sessao.getAttribute(ATRIBUTO_USUARIO_ID);
    }

    /**
     * Usuário autenticado da requisição, para registrar a autoria de uma operação.
     * Vem apenas da sessão no servidor, nunca de dados enviados pelo navegador.
     */
    public static Long exigirUsuarioId(HttpServletRequest request) {
        Long usuarioId = usuarioId(request.getSession(false));

        if (usuarioId == null) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Entre no sistema para continuar.");
        }

        return usuarioId;
    }

    static boolean credencialConfere(HttpSession sessao, Usuario usuario) {
        Object guardada = sessao.getAttribute(ATRIBUTO_CREDENCIAL);
        return guardada != null && guardada.equals(impressao(usuario.getSenhaHash()));
    }

    static String impressao(String senhaHash) {
        if (senhaHash == null) {
            return "";
        }

        try {
            byte[] resumo = MessageDigest.getInstance("SHA-256")
                    .digest(senhaHash.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(resumo);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 indisponível na JVM", exception);
        }
    }
}

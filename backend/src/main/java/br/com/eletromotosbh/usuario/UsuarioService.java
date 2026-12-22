
package br.com.eletromotosbh.usuario;

import br.com.eletromotosbh.mecanico.Mecanico;
import br.com.eletromotosbh.mecanico.MecanicoRepository;
import br.com.eletromotosbh.usuario.dto.UsuarioAtualizacaoRequest;
import br.com.eletromotosbh.usuario.dto.UsuarioCadastroRequest;
import br.com.eletromotosbh.usuario.dto.UsuarioResponse;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

@Service
public class UsuarioService {

    private final UsuarioRepository usuarioRepository;
    private final MecanicoRepository mecanicoRepository;
    private final PasswordEncoder passwordEncoder;

    public UsuarioService(
            UsuarioRepository usuarioRepository,
            MecanicoRepository mecanicoRepository,
            PasswordEncoder passwordEncoder) {
        this.usuarioRepository = usuarioRepository;
        this.mecanicoRepository = mecanicoRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public UsuarioResponse cadastrar(UsuarioCadastroRequest request) {
        String email = normalizarEmail(request.email());

        if (usuarioRepository.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Já existe um usuário cadastrado com este e-mail");
        }

        Mecanico mecanico = buscarMecanicoParaPerfil(
                request.perfil(),
                request.mecanicoId(),
                null);

        Usuario usuario = new Usuario(
                request.nome().trim(),
                email,
                codificarSenha(request.senha()),
                request.perfil(),
                mecanico);

        return converterParaResponse(usuarioRepository.save(usuario));
    }

    @Transactional(readOnly = true)
    public List<UsuarioResponse> listar() {
        return usuarioRepository.findAll(Sort.by("nome", "id"))
                .stream()
                .map(this::converterParaResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public UsuarioResponse buscarPorId(Long id) {
        return converterParaResponse(encontrarUsuario(id));
    }

    @Transactional
    public UsuarioResponse atualizar(
            Long id,
            UsuarioAtualizacaoRequest request) {

        Usuario usuario = encontrarUsuario(id);
        String email = normalizarEmail(request.email());

        usuarioRepository.findByEmailIgnoreCase(email)
                .filter(existente -> !existente.getId().equals(id))
                .ifPresent(existente -> {
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Já existe um usuário cadastrado com este e-mail");
                });

        if (usuario.isAtivo()
                && usuario.getPerfil() == PerfilUsuario.ADMINISTRADOR
                && request.perfil() != PerfilUsuario.ADMINISTRADOR
                && usuarioRepository.countByPerfilAndAtivoTrue(
                        PerfilUsuario.ADMINISTRADOR) <= 1) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Não é possível remover o perfil do último administrador ativo");
        }

        Mecanico mecanico = buscarMecanicoParaPerfil(
                request.perfil(),
                request.mecanicoId(),
                id);

        usuario.atualizarDados(
                request.nome().trim(),
                email,
                request.perfil(),
                mecanico);

        return converterParaResponse(usuario);
    }

    @Transactional
    public UsuarioResponse alterarSenha(Long id, String senha) {
        Usuario usuario = encontrarUsuario(id);
        usuario.atualizarSenha(codificarSenha(senha));

        return converterParaResponse(usuario);
    }

    @Transactional
    public UsuarioResponse alterarStatus(
            Long id,
            boolean ativo,
            String emailAutenticado) {

        Usuario usuario = encontrarUsuario(id);

        if (ativo) {
            if (usuario.getMecanico() != null && !usuario.getMecanico().isAtivo()) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Não é possível ativar este usuário enquanto o mecânico associado estiver inativo. Ative primeiro o mecânico na aba Mecânicos.");
            }

            usuario.ativar();
        } else {
            if (usuario.getEmail().equalsIgnoreCase(emailAutenticado)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Não é permitido inativar a própria conta");
            }

            if (usuario.isAtivo()
                    && usuario.getPerfil() == PerfilUsuario.ADMINISTRADOR
                    && usuarioRepository.countByPerfilAndAtivoTrue(
                            PerfilUsuario.ADMINISTRADOR) <= 1) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Não é possível inativar o último administrador ativo");
            }

            usuario.inativar();
        }

        return converterParaResponse(usuario);
    }

    /** Usado para atualizar a sessão de quem trocou a própria senha. */
    @Transactional(readOnly = true)
    public Usuario buscarEntidade(Long id) {
        return encontrarUsuario(id);
    }

    /**
     * O BCrypt considera apenas os 72 primeiros bytes: uma senha com acentos
     * pode ter até 72 caracteres e ainda assim ultrapassar esse limite.
     */
    private String codificarSenha(String senha) {
        if (senha.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A senha é longa demais. Use até 72 caracteres sem acentos ou uma senha mais curta");
        }

        return passwordEncoder.encode(senha);
    }

    private Usuario encontrarUsuario(Long id) {
        return usuarioRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Usuário não encontrado"));
    }

    private Mecanico buscarMecanicoParaPerfil(
            PerfilUsuario perfil,
            Long mecanicoId,
            Long usuarioIdIgnorado) {

        if (perfil == PerfilUsuario.MECANICO) {
            if (mecanicoId == null) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Informe o mecânico associado ao usuário");
            }

            Mecanico mecanico = mecanicoRepository.findById(mecanicoId)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND,
                            "Mecânico não encontrado"));

            if (!mecanico.isAtivo()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Não é possível associar um usuário a um mecânico inativo");
            }

            usuarioRepository.findByMecanicoId(mecanicoId)
                    .filter(existente -> usuarioIdIgnorado == null
                            || !existente.getId().equals(usuarioIdIgnorado))
                    .ifPresent(existente -> {
                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Este mecânico já possui um usuário associado");
                    });

            return mecanico;
        }

        if (mecanicoId != null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Somente usuários com perfil MECANICO podem ter um mecânico associado");
        }

        return null;
    }

    private String normalizarEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private UsuarioResponse converterParaResponse(Usuario usuario) {
        Mecanico mecanico = usuario.getMecanico();

        return new UsuarioResponse(
                usuario.getId(),
                usuario.getNome(),
                usuario.getEmail(),
                usuario.getPerfil(),
                usuario.isAtivo(),
                mecanico != null ? mecanico.getId() : null,
                mecanico != null ? mecanico.getNome() : null,
                usuario.getDataCadastro());
    }
}

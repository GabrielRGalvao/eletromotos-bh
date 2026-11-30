
package br.com.eletromotosbh.usuario;

import br.com.eletromotosbh.usuario.dto.UsuarioAtualizacaoRequest;
import br.com.eletromotosbh.usuario.dto.UsuarioCadastroRequest;
import br.com.eletromotosbh.usuario.dto.UsuarioResponse;
import br.com.eletromotosbh.usuario.dto.UsuarioSenhaRequest;
import br.com.eletromotosbh.usuario.dto.UsuarioStatusRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/usuarios")
public class UsuarioController {

    private final UsuarioService usuarioService;

    public UsuarioController(UsuarioService usuarioService) {
        this.usuarioService = usuarioService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UsuarioResponse cadastrar(
            @Valid @RequestBody UsuarioCadastroRequest request) {
        return usuarioService.cadastrar(request);
    }

    @GetMapping
    public List<UsuarioResponse> listar() {
        return usuarioService.listar();
    }

    @GetMapping("/{id}")
    public UsuarioResponse buscarPorId(@PathVariable("id") Long id) {
        return usuarioService.buscarPorId(id);
    }

    @PutMapping("/{id}")
    public UsuarioResponse atualizar(
            @PathVariable("id") Long id,
            @Valid @RequestBody UsuarioAtualizacaoRequest request) {
        return usuarioService.atualizar(id, request);
    }

    @PatchMapping("/{id}/senha")
    public UsuarioResponse alterarSenha(
            @PathVariable("id") Long id,
            @Valid @RequestBody UsuarioSenhaRequest request) {
        return usuarioService.alterarSenha(id, request.senha());
    }

    @PatchMapping("/{id}/status")
    public UsuarioResponse alterarStatus(
            @PathVariable("id") Long id,
            @Valid @RequestBody UsuarioStatusRequest request,
            Authentication authentication) {
        return usuarioService.alterarStatus(
                id,
                request.ativo(),
                authentication.getName());
    }
}

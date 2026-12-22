
package br.com.eletromotosbh.usuario;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

    Optional<Usuario> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    Optional<Usuario> findByMecanicoId(Long mecanicoId);

    boolean existsByMecanicoId(Long mecanicoId);

    long countByPerfilAndAtivoTrue(PerfilUsuario perfil);

    boolean existsByPerfil(PerfilUsuario perfil);

    boolean existsByIdAndMecanicoAtivoFalse(Long id);

    @Query("""
            select case when count(usuario) > 0 then true else false end
            from Usuario usuario
            where usuario.email = :email
              and usuario.perfil = :perfil
              and usuario.ativo = true
              and usuario.mecanico.ativo = false
            """)
    boolean existsUsuarioAtivoComMecanicoInativo(
            @Param("email") String email,
            @Param("perfil") PerfilUsuario perfil);
}

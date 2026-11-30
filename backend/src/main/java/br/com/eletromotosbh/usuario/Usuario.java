
package br.com.eletromotosbh.usuario;

import br.com.eletromotosbh.mecanico.Mecanico;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.Locale;

@Entity
@Table(name = "usuarios")
public class Usuario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String nome;

    @Column(nullable = false, length = 255)
    private String email;

    @Column(name = "senha_hash", length = 255)
    private String senhaHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PerfilUsuario perfil;

    @Column(nullable = false)
    private boolean ativo = true;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "mecanico_id", unique = true)
    private Mecanico mecanico;

    @Column(name = "data_cadastro", nullable = false, updatable = false)
    private Instant dataCadastro;

    protected Usuario() {
    }

    public Usuario(
            String nome,
            String email,
            String senhaHash,
            PerfilUsuario perfil,
            Mecanico mecanico) {
        this.nome = nome;
        this.email = normalizarEmail(email);
        this.senhaHash = senhaHash;
        this.perfil = perfil;
        this.mecanico = mecanico;
        validarAssociacaoMecanico();
    }

    @PrePersist
    private void definirDataCadastro() {
        if (dataCadastro == null) {
            dataCadastro = Instant.now();
        }
    }

    @PreUpdate
    private void normalizarEmailAntesDeAtualizar() {
        email = normalizarEmail(email);
        validarAssociacaoMecanico();
    }

    private void validarAssociacaoMecanico() {
        if (perfil == null) {
            throw new IllegalArgumentException("O perfil do usuário é obrigatório.");
        }

        if (perfil == PerfilUsuario.MECANICO && mecanico == null) {
            throw new IllegalArgumentException("Usuários com perfil MECANICO devem estar associados a um mecânico.");
        }

        if (perfil != PerfilUsuario.MECANICO && mecanico != null) {
            throw new IllegalArgumentException(
                    "Somente usuários com perfil MECANICO podem estar associados a um mecânico.");
        }
    }

    private String normalizarEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("O e-mail do usuário é obrigatório.");
        }

        return email.trim().toLowerCase(Locale.ROOT);
    }

    public void atualizarDados(String nome, String email, PerfilUsuario perfil, Mecanico mecanico) {
        this.nome = nome;
        this.email = normalizarEmail(email);
        this.perfil = perfil;
        this.mecanico = mecanico;
        validarAssociacaoMecanico();
    }

    public void atualizarSenha(String senhaHash) {
        if (senhaHash == null || senhaHash.isBlank()) {
            throw new IllegalArgumentException("A senha criptografada é obrigatória.");
        }

        this.senhaHash = senhaHash;
    }

    public void ativar() {
        this.ativo = true;
    }

    public void inativar() {
        this.ativo = false;
    }

    public Long getId() {
        return id;
    }

    public String getNome() {
        return nome;
    }

    public String getEmail() {
        return email;
    }

    public String getSenhaHash() {
        return senhaHash;
    }

    public PerfilUsuario getPerfil() {
        return perfil;
    }

    public boolean isAtivo() {
        return ativo;
    }

    public Mecanico getMecanico() {
        return mecanico;
    }

    public Instant getDataCadastro() {
        return dataCadastro;
    }
}

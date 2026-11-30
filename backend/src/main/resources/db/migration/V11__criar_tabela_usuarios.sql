CREATE TABLE
    usuarios (
        id BIGSERIAL PRIMARY KEY,
        nome VARCHAR(150) NOT NULL,
        email VARCHAR(255) NOT NULL,
        senha_hash VARCHAR(255),
        perfil VARCHAR(30) NOT NULL,
        ativo BOOLEAN NOT NULL DEFAULT TRUE,
        mecanico_id BIGINT UNIQUE,
        data_cadastro TIMESTAMP
        WITH
            TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
            CONSTRAINT fk_usuarios_mecanicos FOREIGN KEY (mecanico_id) REFERENCES mecanicos (id) ON DELETE RESTRICT,
            CONSTRAINT ck_usuarios_perfil CHECK (
                perfil IN ('ADMINISTRADOR', 'ATENDIMENTO', 'MECANICO')
            ),
            CONSTRAINT ck_usuarios_associacao_mecanico CHECK (
                (
                    perfil = 'MECANICO'
                    AND mecanico_id IS NOT NULL
                )
                OR (
                    perfil <> 'MECANICO'
                    AND mecanico_id IS NULL
                )
            )
    );

CREATE UNIQUE INDEX uk_usuarios_email ON usuarios (LOWER(email));
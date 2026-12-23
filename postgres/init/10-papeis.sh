#!/bin/sh
# Cria os papéis de banco da produção (compose.server.yaml). A imagem oficial do
# PostgreSQL executa este script uma única vez, quando o volume de dados ainda
# está vazio; ele não altera um banco já existente.
#
#   migracao   dono do schema public; usado somente pelo Flyway.
#   aplicacao  usado pela aplicação no dia a dia; recebe apenas privilégios de
#              leitura e escrita de dados, concedidos após cada execução do
#              Flyway (db/callback/afterMigrate__conceder_privilegios.sql).
#
# O superusuário (POSTGRES_USER) continua existindo apenas para administração.
# As senhas são lidas do ambiente com \getenv: não aparecem em argumentos de
# processos nem no histórico.

set -eu

: "${APP_DB_MIGRACAO_SENHA:?Defina APP_DB_MIGRACAO_SENHA}"
: "${APP_DB_APLICACAO_SENHA:?Defina APP_DB_APLICACAO_SENHA}"

if [ "$APP_DB_MIGRACAO_SENHA" = "$APP_DB_APLICACAO_SENHA" ] \
  || [ "$APP_DB_MIGRACAO_SENHA" = "$POSTGRES_PASSWORD" ] \
  || [ "$APP_DB_APLICACAO_SENHA" = "$POSTGRES_PASSWORD" ]; then
  echo "As senhas de POSTGRES_PASSWORD, APP_DB_MIGRACAO_SENHA e APP_DB_APLICACAO_SENHA devem ser diferentes entre si." >&2
  exit 1
fi

psql -v ON_ERROR_STOP=1 --no-psqlrc --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<'SQL'
\getenv senha_migracao APP_DB_MIGRACAO_SENHA
\getenv senha_aplicacao APP_DB_APLICACAO_SENHA
\getenv banco POSTGRES_DB

CREATE ROLE migracao LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS
    PASSWORD :'senha_migracao';
CREATE ROLE aplicacao LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS
    PASSWORD :'senha_aplicacao';

-- Somente os dois papéis (além do superusuário) se conectam ao banco.
REVOKE ALL ON DATABASE :"banco" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"banco" TO migracao, aplicacao;

-- O Flyway cria e altera a estrutura como dono do schema.
ALTER SCHEMA public OWNER TO migracao;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO aplicacao;
SQL

# Funções comuns a scripts/backup.sh e scripts/restaurar-backup.sh.
# Este arquivo é carregado com "." e não deve ser executado diretamente.
#
# Configuração (variáveis de ambiente opcionais):
#   BACKUP_ENV_ARQUIVO       segredos do restic (padrão: /etc/eletromotos-bh/backup.env)
#   BACKUP_DIRETORIO_ESTADO  trava, marcadores e área temporária
#                            (padrão: /var/lib/eletromotos-bh/backup)
#   BACKUP_COMPOSE_EXTRA     arquivo Compose adicional, usado somente em testes
#   COMPOSE_PROJECT_NAME     lido pelo próprio Docker Compose; em produção, deixe vazio

readonly RAIZ="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
readonly ARQUIVO_COMPOSE="$RAIZ/compose.server.yaml"
readonly BACKUP_ENV_ARQUIVO="${BACKUP_ENV_ARQUIVO:-/etc/eletromotos-bh/backup.env}"
readonly DIRETORIO_ESTADO="${BACKUP_DIRETORIO_ESTADO:-/var/lib/eletromotos-bh/backup}"

# Caminhos fixos dentro do container do restic (serviços backup e restauracao do
# compose.server.yaml). Precisam ser sempre os mesmos: o restic agrupa os
# snapshots por caminho para aplicar a retenção.
readonly ORIGEM_BANCO="/origem/banco"
readonly ORIGEM_VIDEOS="/origem/vistorias"
readonly ARQUIVO_DUMP="eletromotos.dump"
readonly ARQUIVO_METADADOS="metadados.txt"
readonly ARQUIVO_LISTA_VIDEOS="videos.txt"

# Todo snapshot recebe a etiqueta base; só os que passaram na validação recebem
# também "validado". A retenção considera apenas os validados.
readonly ETIQUETA_BASE="eletromotos-bh"
readonly ETIQUETA_VALIDADO="validado"

log() {
  printf '%s %s\n' "$(date -u '+%Y-%m-%dT%H:%M:%SZ')" "$*"
}

erro() {
  log "ERRO: $*" >&2
  exit 1
}

compose() {
  local arquivos=(-f "$ARQUIVO_COMPOSE")
  if [ -n "${BACKUP_COMPOSE_EXTRA:-}" ]; then
    arquivos+=(-f "$BACKUP_COMPOSE_EXTRA")
  fi
  docker compose --project-directory "$RAIZ" "${arquivos[@]}" "$@"
}

# Carrega os segredos do restic. O arquivo precisa pertencer ao usuário atual e
# não pode ser legível por outros (600 ou 400), porque contém a senha que
# decifra todos os backups.
carregar_configuracao() {
  [ -f "$BACKUP_ENV_ARQUIVO" ] || erro "arquivo de configuração não encontrado: $BACKUP_ENV_ARQUIVO (modelo: backup.env.example)"
  local dono modo
  dono="$(stat -c '%u' "$BACKUP_ENV_ARQUIVO")"
  modo="$(stat -c '%a' "$BACKUP_ENV_ARQUIVO")"
  [ "$dono" = "$(id -u)" ] || erro "$BACKUP_ENV_ARQUIVO deve pertencer ao usuário que executa o backup"
  case "$modo" in
    600|400) ;;
    *) erro "$BACKUP_ENV_ARQUIVO está com permissão $modo; use: chmod 600 $BACKUP_ENV_ARQUIVO" ;;
  esac

  set -a
  # shellcheck disable=SC1090
  . "$BACKUP_ENV_ARQUIVO"
  set +a

  : "${RESTIC_REPOSITORY:?Defina RESTIC_REPOSITORY em $BACKUP_ENV_ARQUIVO}"
  : "${RESTIC_PASSWORD:?Defina RESTIC_PASSWORD em $BACKUP_ENV_ARQUIVO}"
  [ "${#RESTIC_PASSWORD}" -ge 20 ] || erro "RESTIC_PASSWORD deve ter pelo menos 20 caracteres"
  case "$RESTIC_REPOSITORY" in
    s3:*)
      : "${AWS_ACCESS_KEY_ID:?Defina AWS_ACCESS_KEY_ID em $BACKUP_ENV_ARQUIVO}"
      : "${AWS_SECRET_ACCESS_KEY:?Defina AWS_SECRET_ACCESS_KEY em $BACKUP_ENV_ARQUIVO}"
      ;;
  esac

  BACKUP_HOST="${BACKUP_HOST:-eletromotos-bh}"
  BACKUP_RETENCAO_DIARIOS="${BACKUP_RETENCAO_DIARIOS:-7}"
  BACKUP_RETENCAO_SEMANAIS="${BACKUP_RETENCAO_SEMANAIS:-4}"
  BACKUP_AMOSTRA_LEITURA="${BACKUP_AMOSTRA_LEITURA:-10%}"
  BACKUP_DIA_LEITURA_AMOSTRA="${BACKUP_DIA_LEITURA_AMOSTRA:-7}"
  BACKUP_S3_BUCKET_LOOKUP="${BACKUP_S3_BUCKET_LOOKUP:-auto}"

  [[ "$BACKUP_HOST" =~ ^[A-Za-z0-9._-]+$ ]] || erro "BACKUP_HOST inválido"
  [[ "$BACKUP_RETENCAO_DIARIOS" =~ ^[1-9][0-9]*$ ]] || erro "BACKUP_RETENCAO_DIARIOS deve ser um número inteiro positivo"
  [[ "$BACKUP_RETENCAO_SEMANAIS" =~ ^[1-9][0-9]*$ ]] || erro "BACKUP_RETENCAO_SEMANAIS deve ser um número inteiro positivo"
  [[ "$BACKUP_AMOSTRA_LEITURA" =~ ^[0-9]+(\.[0-9]+)?%$ ]] || erro "BACKUP_AMOSTRA_LEITURA deve ser um percentual, por exemplo 10%"
  [[ "$BACKUP_DIA_LEITURA_AMOSTRA" =~ ^[1-7]$ ]] || erro "BACKUP_DIA_LEITURA_AMOSTRA deve ir de 1 (segunda) a 7 (domingo)"
  case "$BACKUP_S3_BUCKET_LOOKUP" in
    auto|dns|path) ;;
    *) erro "BACKUP_S3_BUCKET_LOOKUP deve ser auto, dns ou path" ;;
  esac
}

preparar_estado() {
  mkdir -p "$DIRETORIO_ESTADO"
  chmod 700 "$DIRETORIO_ESTADO"
}

# Impede duas execuções simultâneas de backup ou restauração.
obter_trava() {
  exec 9>"$DIRETORIO_ESTADO/backup.lock"
  flock -n 9 || erro "já existe um backup ou uma restauração em andamento"
}

# Proteção contra executar no lugar errado: o PostgreSQL alvo precisa ter sido
# criado a partir deste compose.server.yaml. Na máquina de desenvolvimento, o
# banco local vem do compose.yaml e o script se recusa a continuar.
conferir_postgres_de_producao() {
  local id arquivos
  id="$(compose ps -q postgres 2>/dev/null || true)"
  [ -n "$id" ] || erro "o serviço postgres do compose.server.yaml não está em execução"
  arquivos="$(docker inspect -f '{{index .Config.Labels "com.docker.compose.project.config_files"}}' "$id")"
  case ",$arquivos," in
    *",$ARQUIVO_COMPOSE,"*) ;;
    *) erro "o container postgres encontrado não foi criado por $ARQUIVO_COMPOSE; nada foi feito" ;;
  esac
  [ "$(docker inspect -f '{{.State.Health.Status}}' "$id")" = "healthy" ] \
    || erro "o PostgreSQL não está saudável (healthy)"
}

# Opções extras para "docker compose run" (por exemplo, -v de uma pasta
# temporária). Cada script define antes de chamar restic_em ou shell_em.
COMPOSE_RUN_EXTRA=()

# Executa o restic no container do serviço indicado (backup ou restauracao).
# As credenciais chegam ao container pelo ambiente, nunca pela linha de comando.
restic_em() {
  local servico="$1"
  shift
  compose run --rm --no-deps -T "${COMPOSE_RUN_EXTRA[@]}" "$servico" \
    --retry-lock 10m -o "s3.bucket-lookup=$BACKUP_S3_BUCKET_LOOKUP" "$@"
}

restic_cmd() {
  restic_em backup "$@"
}

# Executa um comando de shell no container do restic (ferramentas do busybox).
# Com pipefail, um erro no meio de um pipe (por exemplo, do find) faz o comando
# falhar em vez de produzir uma lista incompleta.
shell_em() {
  local servico="$1"
  shift
  compose run --rm --no-deps -T "${COMPOSE_RUN_EXTRA[@]}" --entrypoint sh "$servico" \
    -c "set -eo pipefail; $*"
}

# Confere que todos os arquivos de uma pasta do container pertencem ao UID dos
# vídeos. Retorna erro se algum arquivo tiver outro dono ou se a contagem de
# arquivos conferidos diferir da esperada.
#   $1: serviço; $2: pasta no container; $3: quantidade esperada de arquivos
conferir_donos_videos() {
  local servico="$1" pasta="$2" esperado="$3" uids total outros
  uids="$(shell_em "$servico" "find '$pasta' -type f -exec stat -c %u {} +")" || return 1
  total="$(printf '%s' "$uids" | grep -c . || true)"
  outros="$(printf '%s' "$uids" | grep -cvx "$UID_VIDEOS" || true)"
  [ "$total" = "$esperado" ] && [ "$outros" = "0" ]
}

# Retorna 0 se o repositório existe, 10 se não existe; outros códigos são erro.
repositorio_existe() {
  local codigo=0
  restic_cmd cat config >/dev/null || codigo=$?
  return "$codigo"
}

psql_superusuario() {
  compose exec -T postgres sh -c 'exec psql -X -v ON_ERROR_STOP=1 --no-password -At -U "$POSTGRES_USER" -d "$POSTGRES_DB" "$@"' psql "$@"
}

ler_metadado() {
  local arquivo="$1" chave="$2"
  sed -n "s/^$chave=//p" "$arquivo" | head -n 1
}

# Mesmo UID do usuário "aplicacao" do backend/Dockerfile, dono dos vídeos.
readonly UID_VIDEOS=1001

# Consultas que não dependem de tabelas da aplicação, apenas do catálogo do
# PostgreSQL e da tabela do próprio Flyway: continuam válidas após novas
# migrations.
readonly SQL_VERSAO_FLYWAY="select coalesce((select version from flyway_schema_history where success and version is not null order by installed_rank desc limit 1), '')"
readonly SQL_CONTAGENS="select table_name || '=' || (xpath('/row/c/text()', query_to_xml(format('select count(*) as c from %I.%I', table_schema, table_name), false, true, '')))[1]::text from information_schema.tables where table_schema = 'public' and table_type = 'BASE TABLE' order by 1"
# Gera a consulta que lista os vídeos referenciados no banco, a partir das
# colunas cujo nome segue o padrão video..._chave.
readonly SQL_GERAR_CONSULTA_VIDEOS="select coalesce(string_agg(format('select %I::text from %I.%I where %I is not null', column_name, table_schema, table_name, column_name), ' union '), 'select null::text where false') from information_schema.columns where table_schema = 'public' and column_name like 'video%chave'"

# Resolve "latest" ou um ID (8 a 64 caracteres hexadecimais) para o ID
# completo, considerando apenas snapshots deste sistema.
resolver_snapshot() {
  local pedido="$1" json id
  [[ "$pedido" =~ ^([0-9a-f]{8,64}|latest)$ ]] || erro "snapshot inválido: use latest ou o ID mostrado por --listar"
  if [ "$pedido" = "latest" ]; then
    json="$(restic_cmd snapshots --json --latest 1 --host "$BACKUP_HOST" --tag "$ETIQUETA_BASE,$ETIQUETA_VALIDADO")"
  else
    # O restic não aceita filtros junto com um ID explícito: o host e a
    # etiqueta são conferidos no resultado.
    json="$(restic_cmd snapshots --json "$pedido" || true)"
    printf '%s' "$json" | grep -q "\"hostname\":\"$BACKUP_HOST\"" \
      || erro "snapshot $pedido não encontrado ou não pertence ao host $BACKUP_HOST"
    printf '%s' "$json" | grep -qE "\"tags\":\[[^]]*\"$ETIQUETA_BASE\"" \
      || erro "snapshot $pedido não tem a etiqueta $ETIQUETA_BASE"
  fi
  id="$(printf '%s' "$json" | { grep -oE '"id":"[0-9a-f]{64}"' || true; } | head -n 1 | sed -E 's/"id":"([0-9a-f]+)"/\1/')"
  [ -n "$id" ] || erro "snapshot não encontrado: $pedido"
  printf '%s' "$id"
}

# Extrai os caminhos de arquivos de vídeo de um "restic ls --json".
videos_do_snapshot() {
  { grep '"type":"file"' || true; } \
    | { grep -oE "\"path\":\"$ORIGEM_VIDEOS/[^\"]+\"" || true; } \
    | sed -E "s#\"path\":\"$ORIGEM_VIDEOS/(.*)\"#\1#" \
    | LC_ALL=C sort
}

#!/usr/bin/env bash
# Restauração dos backups do EletroMotos BH (banco e vídeos juntos, a partir
# de um mesmo snapshot do restic).
#
# Uso, na pasta da aplicação na VPS:
#   scripts/restaurar-backup.sh --listar
#       lista os snapshots; os íntegros têm a etiqueta "validado".
#   scripts/restaurar-backup.sh --verificar <snapshot|latest>
#       ensaio de restauração, sem tocar na produção: extrai o snapshot numa
#       pasta temporária, restaura o dump num PostgreSQL descartável (sem rede,
#       dados em memória) e confere hash, migrations e vídeos referenciados.
#   scripts/restaurar-backup.sh --restaurar <snapshot|latest>
#       restauração real no banco e no volume de vídeos de produção. Só aceita
#       destino VAZIO: volume do PostgreSQL recém-criado (com os papéis do
#       postgres/init) e volume de vídeos sem arquivos. backend, frontend e
#       caddy precisam estar parados. Pede confirmação digitada.
#
# Este script nunca apaga dados nem para ou inicia serviços: preparar o
# destino vazio é um passo manual, descrito em docs/producao.md.

set -Eeuo pipefail
umask 077

# shellcheck source=scripts/backup-comum.sh
. "$(dirname "${BASH_SOURCE[0]}")/backup-comum.sh"

uso() {
  sed -n '2,20p' "$0" | sed 's/^# \{0,1\}//'
  exit "${1:-0}"
}

modo="${1:-}"
pedido="${2:-}"
case "$modo" in
  --listar) [ $# -eq 1 ] || uso 2 ;;
  --verificar|--restaurar) [ $# -eq 2 ] || uso 2 ;;
  -h|--help) uso 0 ;;
  *) uso 2 ;;
esac

temporario=""
container_verificacao=""
falhas=0

limpar() {
  local codigo=$?
  if [ -n "$container_verificacao" ]; then
    docker stop -t 5 "$container_verificacao" >/dev/null 2>&1 || true
  fi
  if [ -n "$temporario" ] && [ -d "$temporario" ]; then
    # Os vídeos restaurados pertencem ao UID do backend: a remoção é feita pelo
    # container, como root, para funcionar também sem sudo.
    if [ -d "$temporario/restaurado" ]; then
      COMPOSE_RUN_EXTRA=(-v "$temporario:/limpeza")
      shell_em backup 'rm -rf /limpeza/restaurado' >/dev/null 2>&1 || true
      COMPOSE_RUN_EXTRA=()
    fi
    rm -rf -- "$temporario" || log "AVISO: remova manualmente $temporario"
  fi
  exit "$codigo"
}
trap limpar EXIT

conferir() {
  local descricao="$1"
  shift
  if "$@"; then
    log "OK    $descricao"
  else
    log "FALHA $descricao"
    falhas=$((falhas + 1))
  fi
}

carregar_configuracao
preparar_estado
obter_trava

# Antes de qualquer "docker compose run", em todos os modos: fora da produção
# (por exemplo, na máquina de desenvolvimento), nada é criado nem lido.
conferir_postgres_de_producao

if [ "$modo" = "--listar" ]; then
  restic_cmd snapshots --host "$BACKUP_HOST" --tag "$ETIQUETA_BASE"
  exit 0
fi

snapshot="$(resolver_snapshot "$pedido")"
temporario="$(mktemp -d "$DIRETORIO_ESTADO/restauracao.XXXXXXXX")"
log "Snapshot ${snapshot:0:8} selecionado."

# Lê os metadados e o dump do snapshot e confere o hash registrado no backup.
restic_cmd dump "$snapshot" "$ORIGEM_BANCO/$ARQUIVO_METADADOS" > "$temporario/$ARQUIVO_METADADOS" \
  || erro "o snapshot ${snapshot:0:8} não contém os metadados do backup; ele não pode ser restaurado por este script"
restic_cmd dump "$snapshot" "$ORIGEM_BANCO/$ARQUIVO_LISTA_VIDEOS" > "$temporario/$ARQUIVO_LISTA_VIDEOS" \
  || erro "o snapshot ${snapshot:0:8} não contém a lista de vídeos do backup"
log "Metadados do backup:"
sed 's/^/    /' "$temporario/$ARQUIVO_METADADOS"
hash_esperado="$(ler_metadado "$temporario/$ARQUIVO_METADADOS" dump_sha256)"
versao_esperada="$(ler_metadado "$temporario/$ARQUIVO_METADADOS" versao_flyway)"
videos_esperados="$(ler_metadado "$temporario/$ARQUIVO_METADADOS" videos_arquivos)"
[[ "$hash_esperado" =~ ^[0-9a-f]{64}$ ]] || erro "metadados sem dump_sha256 válido"

restic_cmd dump "$snapshot" "$ORIGEM_BANCO/$ARQUIVO_DUMP" > "$temporario/$ARQUIVO_DUMP"
hash_lido="$(sha256sum "$temporario/$ARQUIVO_DUMP" | awk '{ print $1 }')"
[ "$hash_lido" = "$hash_esperado" ] || erro "o dump do snapshot não confere com o hash registrado no backup"
log "OK    hash do dump confere com os metadados"

# Confere um banco restaurado e a lista de vídeos disponível.
#   $1: função que executa SQL no banco restaurado
#   $2: arquivo com os nomes dos vídeos restaurados (um por linha, ordenado)
conferir_restauracao() {
  local executar_sql="$1" lista_restaurada="$2" versao consulta
  versao="$("$executar_sql" -c "$SQL_VERSAO_FLYWAY")"
  conferir "migrations restauradas até V$versao (backup: V$versao_esperada)" [ "$versao" = "$versao_esperada" ]

  log "Registros por tabela no banco restaurado:"
  "$executar_sql" -c "$SQL_CONTAGENS" | sed 's/^/    /'

  consulta="$("$executar_sql" -c "$SQL_GERAR_CONSULTA_VIDEOS")"
  "$executar_sql" -c "$consulta" | LC_ALL=C sort -u > "$temporario/videos-referenciados.txt"
  LC_ALL=C comm -23 "$temporario/videos-referenciados.txt" "$lista_restaurada" > "$temporario/videos-faltando.txt"
  conferir "$(wc -l < "$temporario/videos-referenciados.txt" | tr -d ' ') vídeos referenciados no banco, todos presentes nos arquivos restaurados" \
    [ ! -s "$temporario/videos-faltando.txt" ]
  if [ -s "$temporario/videos-faltando.txt" ]; then
    log "Vídeos referenciados e ausentes: $(wc -l < "$temporario/videos-faltando.txt" | tr -d ' ')"
  fi
}

if [ "$modo" = "--verificar" ]; then
  # 1. Extrai o snapshot inteiro e confere o conteúdo dos arquivos (--verify).
  mkdir "$temporario/restaurado"
  COMPOSE_RUN_EXTRA=(-v "$temporario/restaurado:/restaurado")
  restic_cmd restore "$snapshot" --target /restaurado --verify > /dev/null
  shell_em backup "cd /restaurado$ORIGEM_VIDEOS && find . -type f | sed 's#^\./##' | LC_ALL=C sort" \
    > "$temporario/videos-restaurados.txt"
  quantidade_restaurada="$(wc -l < "$temporario/videos-restaurados.txt" | tr -d ' ')"
  conferir "arquivos de vídeo restaurados: $quantidade_restaurada (backup: $videos_esperados)" \
    [ "$quantidade_restaurada" -ge "$videos_esperados" ]
  conferir "dono dos vídeos preservado (UID $UID_VIDEOS) nos $quantidade_restaurada arquivos" \
    conferir_donos_videos backup "/restaurado$ORIGEM_VIDEOS" "$quantidade_restaurada"
  COMPOSE_RUN_EXTRA=()

  # 2. PostgreSQL descartável: mesma imagem da produção, sem rede, dados em
  #    memória, papéis criados pelo mesmo postgres/init da produção.
  imagem="$(compose config --images | grep -E '^postgres:' | head -n 1)"
  [ -n "$imagem" ] || erro "imagem do PostgreSQL não encontrada no compose.server.yaml"
  container_verificacao="eletromotos-verificacao-$$"
  # od lê exatamente 24 bytes: sem SIGPIPE, que o pipefail trataria como erro.
  gerar_senha() { od -An -tx1 -N24 /dev/urandom | tr -d ' \n'; }
  (
    export POSTGRES_PASSWORD APP_DB_MIGRACAO_SENHA APP_DB_APLICACAO_SENHA
    POSTGRES_PASSWORD="$(gerar_senha)"
    APP_DB_MIGRACAO_SENHA="$(gerar_senha)"
    APP_DB_APLICACAO_SENHA="$(gerar_senha)"
    docker run -d --rm --name "$container_verificacao" --network none \
      --memory 768m --tmpfs /var/lib/postgresql/data \
      -v "$RAIZ/postgres/init:/docker-entrypoint-initdb.d:ro" \
      -e POSTGRES_DB=verificacao -e POSTGRES_USER=verificacao \
      -e POSTGRES_PASSWORD -e APP_DB_MIGRACAO_SENHA -e APP_DB_APLICACAO_SENHA \
      "$imagem" > /dev/null
  )
  pronto=0
  for _ in $(seq 1 60); do
    # Sem pipe: com pipefail, o grep -q encerraria antes do docker logs, que
    # morreria por SIGPIPE e faria a linha parecer falha.
    if grep -q 'PostgreSQL init process complete' < <(docker logs "$container_verificacao" 2>&1) \
      && docker exec "$container_verificacao" pg_isready -q -U verificacao -d verificacao; then
      pronto=1
      break
    fi
    sleep 2
  done
  [ "$pronto" -eq 1 ] || erro "o PostgreSQL descartável não ficou pronto"

  docker cp "$temporario/$ARQUIVO_DUMP" "$container_verificacao:/tmp/restauracao.dump"
  docker exec "$container_verificacao" pg_restore --no-password -U verificacao -d verificacao \
    --exit-on-error --single-transaction /tmp/restauracao.dump
  log "OK    pg_restore concluído sem erros no PostgreSQL descartável"

  sql_descartavel() {
    docker exec -i "$container_verificacao" psql -X -v ON_ERROR_STOP=1 -At -U verificacao -d verificacao "$@"
  }
  conferir_restauracao sql_descartavel "$temporario/videos-restaurados.txt"

  if [ "$falhas" -eq 0 ]; then
    printf '%s snapshot=%s resultado=ok\n' "$(date -u '+%Y-%m-%dT%H:%M:%SZ')" "${snapshot:0:8}" \
      > "$DIRETORIO_ESTADO/ultima-verificacao"
    log "Verificação concluída: o snapshot ${snapshot:0:8} pode ser restaurado."
    exit 0
  fi
  printf '%s snapshot=%s resultado=falha falhas=%s\n' "$(date -u '+%Y-%m-%dT%H:%M:%SZ')" "${snapshot:0:8}" "$falhas" \
    > "$DIRETORIO_ESTADO/ultima-verificacao"
  erro "verificação do snapshot ${snapshot:0:8} com $falhas falha(s)"
fi

# --restaurar: somente em destino vazio, com a aplicação parada.
for servico in backend frontend caddy; do
  [ -z "$(compose ps -q "$servico" 2>/dev/null || true)" ] \
    || erro "o serviço $servico está em execução; pare antes: docker compose -f compose.server.yaml stop backend frontend caddy"
done
[ "$(psql_superusuario -c "select count(*) from pg_tables where schemaname = 'public'")" = "0" ] \
  || erro "o banco de produção não está vazio; a restauração só é feita num volume novo (veja docs/producao.md)"
[ "$(psql_superusuario -c "select count(*) from pg_roles where rolname in ('migracao', 'aplicacao')")" = "2" ] \
  || erro "os papéis migracao e aplicacao não existem; o volume não foi criado pelo postgres/init"
[ -z "$(shell_em restauracao "find $ORIGEM_VIDEOS -mindepth 1 | head -n 1")" ] \
  || erro "o volume de vídeos não está vazio; a restauração só é feita num volume vazio"

if [ "${BACKUP_CONFIRMAR_RESTAURACAO:-}" != "RESTAURAR" ]; then
  [ -t 0 ] || erro "confirmação necessária: execute num terminal interativo"
  printf '\nO banco e os vídeos de produção serão restaurados a partir do snapshot %s.\n' "${snapshot:0:8}"
  read -r -p 'Digite RESTAURAR para continuar: ' resposta
  [ "$resposta" = "RESTAURAR" ] || erro "restauração cancelada"
fi

log "Restaurando o banco..."
compose cp "$temporario/$ARQUIVO_DUMP" postgres:/tmp/restauracao.dump
compose exec -T postgres sh -c \
  'pg_restore --no-password -U "$POSTGRES_USER" -d "$POSTGRES_DB" --exit-on-error --single-transaction /tmp/restauracao.dump; codigo=$?; rm -f /tmp/restauracao.dump; exit $codigo'
log "OK    banco restaurado"

log "Restaurando os vídeos..."
restic_em restauracao restore "$snapshot:$ORIGEM_VIDEOS" --target "$ORIGEM_VIDEOS" --verify > /dev/null
shell_em restauracao "cd $ORIGEM_VIDEOS && find . -type f | sed 's#^\./##' | LC_ALL=C sort" \
  > "$temporario/videos-restaurados.txt"
quantidade_restaurada="$(wc -l < "$temporario/videos-restaurados.txt" | tr -d ' ')"
conferir "arquivos de vídeo restaurados: $quantidade_restaurada (backup: $videos_esperados)" \
  [ "$quantidade_restaurada" -ge "$videos_esperados" ]
conferir "dono dos vídeos preservado (UID $UID_VIDEOS) nos $quantidade_restaurada arquivos" \
  conferir_donos_videos restauracao "$ORIGEM_VIDEOS" "$quantidade_restaurada"

conferir_restauracao psql_superusuario "$temporario/videos-restaurados.txt"

[ "$falhas" -eq 0 ] || erro "restauração concluída com $falhas falha(s) na conferência; não inicie a aplicação antes de analisar"
imagem_backend="$(ler_metadado "$temporario/$ARQUIVO_METADADOS" imagem_backend)"
log "Restauração concluída. Próximos passos:"
log "  1. no .env, use a versão do backup ou uma mais nova: $imagem_backend"
log "  2. docker compose -f compose.server.yaml up -d"

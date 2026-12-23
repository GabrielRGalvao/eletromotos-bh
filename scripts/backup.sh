#!/usr/bin/env bash
# Backup de produção do EletroMotos BH: banco PostgreSQL e vídeos das vistorias,
# criptografados pelo restic e enviados a um repositório externo à VPS
# (S3 compatível). Executado diariamente pelo timer do systemd
# (deploy/systemd/eletromotos-backup.timer).
#
# Uso, na pasta da aplicação na VPS:
#   scripts/backup.sh                 executa o backup
#   scripts/backup.sh --inicializar   cria o repositório restic (uma única vez)
#   scripts/backup.sh --remover-travas
#       remove travas deixadas no repositório por um backup interrompido
#       (queda de energia, processo morto). Use só com a certeza de que nenhum
#       outro restic acessa o repositório; sem isso, o restic ignora sozinho
#       uma trava abandonada após 30 minutos.
#   scripts/backup.sh --help
#
# Etapas do backup. Qualquer falha interrompe tudo, registra a etapa e
# retorna código diferente de zero; a retenção só roda no final:
#   1. confere configuração, trava e o PostgreSQL de produção;
#   2. pg_dump em formato customizado (uma única transação: cópia consistente,
#      com o histórico do Flyway, sem depender das migrations);
#   3. confere o dump com pg_restore --list;
#   4. registra metadados (versões, hash do dump, lista de vídeos);
#   5. restic backup do dump, dos metadados e do volume de vídeos, num único
#      snapshot (banco primeiro, vídeos depois);
#   6. restic check e validação do snapshot novo: hash do dump lido de volta do
#      repositório e presença de todos os vídeos;
#   7. no dia configurado, leitura de uma amostra dos dados do repositório;
#   8. somente então marca o snapshot como "validado" e aplica a retenção
#      (7 diários e 4 semanais), que considera apenas snapshots validados;
#   9. restic check após a limpeza.
#
# Segredos: lidos de BACKUP_ENV_ARQUIVO (padrão /etc/eletromotos-bh/backup.env,
# permissão 600). O .env da aplicação nunca entra no backup.

set -Eeuo pipefail
umask 077

# shellcheck source=scripts/backup-comum.sh
. "$(dirname "${BASH_SOURCE[0]}")/backup-comum.sh"

uso() {
  sed -n '2,34p' "$0" | sed 's/^# \{0,1\}//'
  exit "${1:-0}"
}

modo="backup"
case "${1:-}" in
  "") ;;
  --inicializar) modo="inicializar" ;;
  --remover-travas) modo="remover-travas" ;;
  -h|--help) uso 0 ;;
  *) printf 'opção desconhecida: %s (use --help)\n' "$1" >&2; exit 2 ;;
esac
[ $# -le 1 ] || { printf 'argumentos demais (use --help)\n' >&2; exit 2; }

etapa="início"
temporario=""

# Registra a falha e encerra. Toda falha passa por aqui: pelo trap ERR (comando
# que falhou) ou por falhar (condição verificada pelo próprio script).
finalizar_com_falha() {
  local codigo="$1"
  trap - ERR
  log "FALHA na etapa \"$etapa\" (código $codigo). Nenhum backup antigo foi removido."
  if [ -d "$DIRETORIO_ESTADO" ]; then
    printf '%s etapa=%s codigo=%s\n' "$(date -u '+%Y-%m-%dT%H:%M:%SZ')" "$etapa" "$codigo" \
      > "$DIRETORIO_ESTADO/ultima-falha" || true
  fi
  exit 1
}

registrar_falha() {
  finalizar_com_falha "$?"
}

limpar() {
  if [ -n "$temporario" ] && [ -d "$temporario" ]; then
    rm -rf -- "$temporario"
  fi
}

trap registrar_falha ERR
trap limpar EXIT

falhar() {
  log "ERRO: $*" >&2
  finalizar_com_falha 1
}

# Erros detectados pelas funções comuns também registram a falha.
erro() {
  falhar "$@"
}

carregar_configuracao
preparar_estado
obter_trava

# Antes de qualquer "docker compose run": fora da produção, nada é criado.
etapa="verificação do ambiente"
conferir_postgres_de_producao

if [ "$modo" = "inicializar" ]; then
  etapa="inicialização do repositório"
  codigo=0
  repositorio_existe || codigo=$?
  case "$codigo" in
    0) log "O repositório já existe; nada a fazer." ;;
    10)
      restic_cmd init
      log "Repositório criado. Guarde RESTIC_PASSWORD fora da VPS: sem ela, nenhum backup pode ser restaurado."
      ;;
    *) falhar "não foi possível acessar o repositório (código $codigo do restic)" ;;
  esac
  exit 0
fi

if [ "$modo" = "remover-travas" ]; then
  etapa="remoção de travas"
  log "Travas existentes no repositório:"
  restic_cmd list locks
  restic_cmd unlock --remove-all
  log "Travas removidas."
  exit 0
fi

inicio="$(date +%s)"
log "Início do backup (host $BACKUP_HOST)."

etapa="acesso ao repositório"
codigo=0
repositorio_existe || codigo=$?
case "$codigo" in
  0) ;;
  10) falhar "repositório não inicializado: execute scripts/backup.sh --inicializar" ;;
  *) falhar "não foi possível acessar o repositório (código $codigo do restic)" ;;
esac

temporario="$(mktemp -d "$DIRETORIO_ESTADO/tmp.XXXXXXXX")"
banco="$temporario/banco"
mkdir "$banco"

etapa="espaço em disco"
tamanho_banco="$(psql_superusuario -c 'select pg_database_size(current_database())')"
livre="$(df -P -B1 "$temporario" | awk 'NR == 2 { print $4 }')"
[[ "$tamanho_banco" =~ ^[0-9]+$ && "$livre" =~ ^[0-9]+$ ]] || falhar "não foi possível medir o banco ou o disco"
[ "$livre" -gt "$tamanho_banco" ] || falhar "espaço insuficiente em $DIRETORIO_ESTADO para o dump ($livre bytes livres, banco com $tamanho_banco bytes)"

etapa="dump do PostgreSQL"
compose exec -T postgres sh -c \
  'exec pg_dump --no-password -U "$POSTGRES_USER" -d "$POSTGRES_DB" --format=custom --compress=6' \
  > "$banco/$ARQUIVO_DUMP"
[ -s "$banco/$ARQUIVO_DUMP" ] || falhar "o dump ficou vazio"

etapa="conferência do dump"
compose exec -T postgres pg_restore --list < "$banco/$ARQUIVO_DUMP" > "$temporario/indice.txt"
grep -q 'TABLE DATA public flyway_schema_history' "$temporario/indice.txt" \
  || falhar "o dump não contém os dados de flyway_schema_history"
objetos="$(grep -cvE '^;|^$' "$temporario/indice.txt" || true)"

etapa="metadados"
versao_flyway="$(psql_superusuario -c "$SQL_VERSAO_FLYWAY")"
[ -n "$versao_flyway" ] || falhar "não foi possível ler a versão das migrations"
id_backend="$(compose ps -q backend 2>/dev/null || true)"
imagem_backend="desconhecida (backend parado)"
if [ -n "$id_backend" ]; then
  imagem_backend="$(docker inspect -f '{{.Config.Image}}' "$id_backend")"
fi
imagem_postgres="$(docker inspect -f '{{.Config.Image}}' "$(compose ps -q postgres)")"
hash_dump="$(sha256sum "$banco/$ARQUIVO_DUMP" | awk '{ print $1 }')"
bytes_dump="$(stat -c '%s' "$banco/$ARQUIVO_DUMP")"

# Lista dos vídeos no momento do backup, lida do volume em modo somente leitura.
shell_em backup "cd $ORIGEM_VIDEOS && find . -type f | sed 's#^\./##' | LC_ALL=C sort" \
  > "$banco/$ARQUIVO_LISTA_VIDEOS"
quantidade_videos="$(wc -l < "$banco/$ARQUIVO_LISTA_VIDEOS" | tr -d ' ')"

cat > "$banco/$ARQUIVO_METADADOS" <<EOF
data_utc=$(date -u '+%Y-%m-%dT%H:%M:%SZ')
host=$BACKUP_HOST
imagem_backend=$imagem_backend
imagem_postgres=$imagem_postgres
versao_flyway=$versao_flyway
dump_arquivo=$ARQUIVO_DUMP
dump_sha256=$hash_dump
dump_bytes=$bytes_dump
dump_objetos=$objetos
videos_arquivos=$quantidade_videos
EOF

etapa="envio ao repositório (restic backup)"
COMPOSE_RUN_EXTRA=(-v "$banco:$ORIGEM_BANCO:ro")
codigo=0
restic_cmd backup --json --host "$BACKUP_HOST" --tag "$ETIQUETA_BASE" \
  "$ORIGEM_BANCO" "$ORIGEM_VIDEOS" > "$temporario/backup.json" || codigo=$?
COMPOSE_RUN_EXTRA=()
snapshot="$({ grep '"message_type":"summary"' "$temporario/backup.json" || true; } \
  | { grep -oE '"snapshot_id":"[0-9a-f]{64}"' || true; } | head -n 1 | sed -E 's/.*:"([0-9a-f]+)"/\1/')"
case "$codigo" in
  0) ;;
  3) falhar "o restic não conseguiu ler alguns arquivos; o snapshot ${snapshot:0:8} ficou incompleto e não será validado" ;;
  *) falhar "o restic backup terminou com código $codigo" ;;
esac
[ -n "$snapshot" ] || falhar "o restic não informou o snapshot criado"
log "Snapshot ${snapshot:0:8} criado ($quantidade_videos vídeos, dump de $bytes_dump bytes)."

etapa="verificação do repositório (restic check)"
restic_cmd check

etapa="validação do snapshot novo"
hash_repositorio="$(restic_cmd dump "$snapshot" "$ORIGEM_BANCO/$ARQUIVO_DUMP" | sha256sum | awk '{ print $1 }')"
[ "$hash_repositorio" = "$hash_dump" ] || falhar "o dump lido do repositório difere do original"
restic_cmd dump "$snapshot" "$ORIGEM_BANCO/$ARQUIVO_METADADOS" > "$temporario/metadados-lidos.txt"
cmp -s "$temporario/metadados-lidos.txt" "$banco/$ARQUIVO_METADADOS" \
  || falhar "os metadados lidos do repositório diferem dos originais"

restic_cmd ls --json "$snapshot" | videos_do_snapshot > "$temporario/videos-snapshot.txt"
LC_ALL=C comm -23 "$banco/$ARQUIVO_LISTA_VIDEOS" "$temporario/videos-snapshot.txt" > "$temporario/videos-ausentes.txt"
if [ -s "$temporario/videos-ausentes.txt" ]; then
  # Um vídeo só pode faltar no snapshot se deixou de existir no volume durante o
  # backup (envio que falhou e foi descartado pelo backend).
  COMPOSE_RUN_EXTRA=(-v "$temporario/videos-ausentes.txt:/ausentes.txt:ro")
  ainda_existem="$(shell_em backup "cd $ORIGEM_VIDEOS && while IFS= read -r f; do [ -e \"\$f\" ] && echo \"\$f\"; done < /ausentes.txt; true")"
  COMPOSE_RUN_EXTRA=()
  [ -z "$ainda_existem" ] || falhar "vídeos presentes no volume não estão no snapshot: $(printf '%s' "$ainda_existem" | wc -l | tr -d ' ') arquivo(s)"
fi

if [ "$(date +%u)" = "$BACKUP_DIA_LEITURA_AMOSTRA" ]; then
  etapa="leitura de amostra do repositório"
  restic_cmd check --read-data-subset="$BACKUP_AMOSTRA_LEITURA"
fi

etapa="marcação do snapshot como validado"
restic_cmd tag --add "$ETIQUETA_VALIDADO" "$snapshot" > /dev/null

# A partir daqui o snapshot novo está íntegro e marcado: só agora backups
# antigos podem ser removidos. Snapshots sem a etiqueta "validado" (incompletos
# ou que falharam na validação) nunca são removidos automaticamente.
etapa="retenção (forget --prune)"
restic_cmd forget --host "$BACKUP_HOST" --tag "$ETIQUETA_BASE,$ETIQUETA_VALIDADO" \
  --group-by host,paths \
  --keep-daily "$BACKUP_RETENCAO_DIARIOS" --keep-weekly "$BACKUP_RETENCAO_SEMANAIS" \
  --prune

etapa="verificação após a retenção (restic check)"
restic_cmd check

etapa="registro do sucesso"
ultimo="$(resolver_snapshot latest)"
printf '%s snapshot=%s videos=%s flyway=%s duracao_s=%s\n' \
  "$(date -u '+%Y-%m-%dT%H:%M:%SZ')" "${ultimo:0:8}" "$quantidade_videos" "$versao_flyway" \
  "$(( $(date +%s) - inicio ))" > "$DIRETORIO_ESTADO/ultimo-sucesso"
log "Backup concluído e validado: snapshot ${ultimo:0:8}, migrations até V$versao_flyway, $quantidade_videos vídeos."

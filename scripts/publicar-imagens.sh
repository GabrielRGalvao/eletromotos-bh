#!/usr/bin/env bash
# Constrói fora da VPS as imagens do backend e do frontend (linux/amd64),
# exporta as duas para um arquivo .tar.gz e, opcionalmente, envia esse arquivo
# à VPS por SSH, onde as imagens são carregadas com "docker load".
#
# Uso, a partir de qualquer pasta do repositório:
#   scripts/publicar-imagens.sh                          constrói e exporta
#   scripts/publicar-imagens.sh --enviar usuario@vps     constrói, exporta e envia
#   scripts/publicar-imagens.sh --simular [--enviar ...] apenas mostra os comandos
#
# A versão é o SHA curto do commit atual (12 caracteres). Por isso a árvore de
# trabalho precisa estar limpa: a imagem publicada corresponde exatamente a um
# commit.
#
# Este script não faz deploy. Depois do envio, na VPS:
#   1. defina APP_VERSION=<versão> no .env;
#   2. execute: docker compose -f compose.server.yaml up -d
#
# Não há senhas, tokens ou chaves aqui: o SSH usa a chave e a configuração
# (~/.ssh/config) do próprio usuário.
#
# Variável opcional: DIRETORIO_SAIDA (padrão: ~/eletromotos-bh-imagens).

set -euo pipefail

readonly PLATAFORMA="linux/amd64"
readonly IMAGEM_BACKEND="eletromotos-bh/backend"
readonly IMAGEM_FRONTEND="eletromotos-bh/frontend"
readonly DIRETORIO_SAIDA="${DIRETORIO_SAIDA:-$HOME/eletromotos-bh-imagens}"

destino=""
simular=0

erro() {
  printf 'ERRO: %s\n' "$*" >&2
  exit 1
}

uso() {
  sed -n '2,24p' "$0" | sed 's/^# \{0,1\}//'
  exit "${1:-0}"
}

# Mostra o comando e, fora do modo de simulação, executa.
executar() {
  printf '+ %s\n' "$*"
  if [ "$simular" -eq 0 ]; then
    "$@"
  fi
}

while [ $# -gt 0 ]; do
  case "$1" in
    --enviar)
      [ $# -ge 2 ] || erro "informe o destino após --enviar (ex.: usuario@vps)"
      destino="$2"
      shift 2
      ;;
    --simular)
      simular=1
      shift
      ;;
    -h|--help)
      uso 0
      ;;
    *)
      erro "opção desconhecida: $1 (use --help)"
      ;;
  esac
done

# Aceita "usuario@host" ou um alias do ~/.ssh/config; recusa espaços e
# caracteres que poderiam ser interpretados como opções ou comandos.
if [ -n "$destino" ] && ! [[ "$destino" =~ ^([A-Za-z0-9._-]+@)?[A-Za-z0-9][A-Za-z0-9.-]*$ ]]; then
  erro "destino SSH inválido: use usuario@host ou um alias do ~/.ssh/config"
fi

command -v git >/dev/null || erro "git não encontrado"
command -v docker >/dev/null || erro "docker não encontrado"

raiz="$(git rev-parse --show-toplevel)" || erro "execute dentro do repositório do projeto"
cd "$raiz"

if [ -n "$(git status --porcelain)" ]; then
  if [ "$simular" -eq 1 ]; then
    printf 'AVISO: há alterações não commitadas; uma publicação real seria recusada.\n'
  else
    erro "há alterações não commitadas. Faça o commit antes: a versão publicada precisa corresponder a um commit."
  fi
fi

versao="$(git rev-parse --short=12 HEAD)"
revisao="$(git rev-parse HEAD)"
arquivo="$DIRETORIO_SAIDA/eletromotos-bh-$versao.tar.gz"

printf 'Versão: %s (commit %s)\n' "$versao" "$revisao"
printf 'Plataforma: %s\n' "$PLATAFORMA"
[ "$simular" -eq 1 ] && printf 'Modo de simulação: nada será executado.\n'

executar docker build --platform "$PLATAFORMA" \
  --label "org.opencontainers.image.revision=$revisao" \
  --tag "$IMAGEM_BACKEND:$versao" backend

executar docker build --platform "$PLATAFORMA" \
  --label "org.opencontainers.image.revision=$revisao" \
  --tag "$IMAGEM_FRONTEND:$versao" frontend

executar mkdir -p "$DIRETORIO_SAIDA"

# Grava num arquivo temporário e só renomeia no fim, para nunca deixar um
# arquivo incompleto com o nome definitivo.
printf '+ docker save %s %s | gzip > %s\n' "$IMAGEM_BACKEND:$versao" "$IMAGEM_FRONTEND:$versao" "$arquivo"
if [ "$simular" -eq 0 ]; then
  docker save "$IMAGEM_BACKEND:$versao" "$IMAGEM_FRONTEND:$versao" | gzip > "$arquivo.parcial"
  mv "$arquivo.parcial" "$arquivo"
  sha256sum "$arquivo"
fi

if [ -n "$destino" ]; then
  printf '+ gunzip -c %s | ssh %s docker load\n' "$arquivo" "$destino"
  if [ "$simular" -eq 0 ]; then
    gunzip -c "$arquivo" | ssh -- "$destino" docker load
  fi

  executar ssh -- "$destino" docker image inspect --format "'{{.RepoTags}}'" \
    "$IMAGEM_BACKEND:$versao" "$IMAGEM_FRONTEND:$versao"
fi

printf '\nConcluído. Próximos passos na VPS:\n'
printf '  1. no .env: APP_VERSION=%s\n' "$versao"
printf '  2. docker compose -f compose.server.yaml up -d\n'

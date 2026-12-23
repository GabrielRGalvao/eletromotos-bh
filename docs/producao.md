# Produção

Este guia cobre a instalação e a operação do EletroMotos BH numa VPS, usando o `compose.server.yaml`.

As imagens da aplicação são construídas fora da VPS e enviadas prontas. O banco de produção começa vazio.

Os outros arquivos Compose não servem para produção:

- `compose.yaml`: só o PostgreSQL do desenvolvimento local.
- `compose.prod.yaml`: homologação local, com build e porta `127.0.0.1:8081`.

## Visão geral

```text
internet ──80/443──> caddy ──(borda)──> frontend (Nginx) ──(interna)──> backend ──(interna)──> postgres
```

| Serviço    | Imagem                                    | Redes              | Memória |
| ---------- | ----------------------------------------- | ------------------ | ------- |
| `caddy`    | `caddy:2.11.9-alpine` (digest fixo)       | `borda`            | 256 MB  |
| `frontend` | `eletromotos-bh/frontend:${APP_VERSION}`  | `borda`, `interna` | 128 MB  |
| `backend`  | `eletromotos-bh/backend:${APP_VERSION}`   | `interna`          | 1 GB    |
| `postgres` | `postgres:17.12` (digest fixo)            | `interna`          | 768 MB  |
| `backup` e `restauracao` | `restic/restic:0.20.0` (digest fixo) | `backup` | 512 MB |

Pontos principais:

- **Caddy.** É o único serviço com portas publicadas (80, 443 e 443/udp). Cuida do HTTPS e dos cabeçalhos de segurança.
- **Redes.** A `interna` é `internal: true`: backend e PostgreSQL não têm saída para a internet e não publicam portas. O Caddy alcança apenas o Nginx. O Nginx é a ponte entre as duas redes.
- **Backup.** Os serviços `backup` e `restauracao` (restic) ficam em perfis próprios: `up -d` não os inicia. Eles só rodam sob demanda, pelos scripts da seção 10, na rede `backup`, que tem saída para a internet e não alcança a `interna`.
- **Volumes:**
  - `postgres_data`: banco;
  - `vistorias_data`: vídeos das vistorias;
  - `caddy_data`: certificados;
  - `caddy_config`;
  - `restic_cache`: cache do restic, que pode ser apagado e é refeito sozinho.
- **Logs do Docker.** Rotação de 3 arquivos de 10 MB por serviço.

## 1. Requisitos e preparação da VPS

**Requisitos:**

- Linux **x86-64 (amd64)**. O script de publicação constrói as imagens para `linux/amd64`.
- Docker Engine com o plugin Compose (`docker compose`).
- Memória: os limites dos containers somam cerca de 2,2 GB. Some a isso o sistema operacional e uma folga.
- Disco: inclua o banco, os vídeos (até 100 MB por envio) e as imagens das versões mantidas para rollback. Durante o backup, há também uma cópia temporária do dump do banco. Os backups em si ficam fora da VPS (seção 10).
- `systemd` e `flock` (util-linux), presentes nas distribuições comuns, para o agendamento do backup.
- Acesso SSH por chave, a partir da máquina que constrói as imagens.

**Arquivos na VPS:** coloque numa pasta própria, por exemplo `/opt/eletromotos-bh`, somente estes arquivos:

```text
eletromotos-bh/
├── compose.server.yaml
├── Caddyfile
├── backup.env.example        (modelo; o arquivo real fica em /etc/eletromotos-bh)
├── postgres/
│   └── init/
│       └── 10-papeis.sh      (precisa continuar executável)
├── scripts/
│   ├── backup.sh             (executáveis)
│   ├── backup-comum.sh
│   └── restaurar-backup.sh
├── deploy/
│   └── systemd/              (units do backup e da verificação)
└── .env                      (criado na VPS, nunca versionado)
```

`compose.backup-teste.yaml` é usado só em testes e não vai para a VPS.

O código-fonte não é necessário na VPS.

**Não renomeie nem troque a pasta.** O Compose usa o nome da pasta como nome do projeto, e os volumes recebem esse prefixo (`eletromotos-bh_postgres_data` e outros). Executar a partir de outra pasta cria volumes novos e vazios.

**Como usar os comandos deste guia:** execute todos dentro dessa pasta. Eles usam sempre `-f compose.server.yaml`.

## 2. DNS, domínio, firewall e HTTPS

**DNS e domínio:**

1. Escolha o domínio público. Ele será o valor de `APP_DOMAIN` no `.env`, por exemplo `sistema.eletromotosbh.com.br`.
2. Crie no DNS um registro `A` apontando o domínio para o IPv4 da VPS. Se a VPS tiver IPv6, crie também um registro `AAAA`. Caso contrário, não crie.
3. Espere o DNS propagar **antes** do primeiro `up`. O Caddy obtém o certificado assim que inicia.

**Firewall:** libere só o necessário na entrada.

| Porta   | Protocolo | Uso                                                  |
| ------- | --------- | ---------------------------------------------------- |
| 22      | TCP       | SSH (de preferência só a partir de IPs conhecidos)   |
| 80      | TCP       | Validação do certificado e redirecionamento a HTTPS  |
| 443     | TCP       | HTTPS                                                |
| 443     | UDP       | HTTP/3                                               |

Cuidados:

- **Portas publicadas furam o firewall do host.** O Docker cria regras próprias de iptables, e portas publicadas por containers não passam pelas regras do `ufw`. Neste Compose, só o Caddy publica portas, e só 80 e 443. Não adicione `ports:` a outros serviços.
- **O banco não deve ficar acessível pela internet.** O PostgreSQL não tem porta publicada. Para administração, use `docker compose exec`, descrito na seção 5.

**HTTPS:**

- O Caddy obtém e renova sozinho o certificado do domínio definido em `APP_DOMAIN`. Para isso, as portas 80 e 443 precisam estar acessíveis da internet.
- Os certificados ficam no volume `caddy_data`. Não apague esse volume: emitir certificados de novo várias vezes pode esbarrar nos limites da autoridade certificadora.
- O Caddy redireciona HTTP para HTTPS e envia os cabeçalhos definidos no `Caddyfile`:
  - HSTS, `X-Content-Type-Options`, `X-Frame-Options` e `Referrer-Policy`;
  - `Permissions-Policy`;
  - uma CSP em modo `Report-Only`, que só registra violações no console do navegador e ainda não bloqueia nada.

## 3. Configuração segura do `.env`

**Criar o arquivo:**

1. Crie o `.env` na pasta da aplicação, a partir do modelo `.env.example` do repositório.
2. Restrinja o acesso:

   ```bash
   chmod 600 .env
   ```

   Confirme com `ls -l .env`. O resultado deve ser `-rw-------`, e o dono deve ser o usuário que administra a aplicação.

**Variáveis usadas pelo `compose.server.yaml`:**

| Variável                 | Obrigatória | Uso                                                                  |
| ------------------------ | ----------- | -------------------------------------------------------------------- |
| `POSTGRES_DB`            | sim         | Nome do banco                                                        |
| `POSTGRES_USER`          | sim         | Superusuário do PostgreSQL (somente administração)                   |
| `POSTGRES_PASSWORD`      | sim         | Senha do superusuário                                                |
| `APP_DB_MIGRACAO_SENHA`  | sim         | Senha do papel `migracao` (Flyway)                                   |
| `APP_DB_APLICACAO_SENHA` | sim         | Senha do papel `aplicacao` (aplicação)                               |
| `APP_DOMAIN`             | sim         | Domínio público usado pelo Caddy                                     |
| `APP_VERSION`            | sim         | Versão das imagens (SHA curto informado pelo script de publicação)   |
| `APP_ADMIN_NOME`         | não         | Nome do primeiro administrador                                       |
| `APP_ADMIN_EMAIL`        | só na 1ª vez | E-mail do primeiro administrador                                    |
| `APP_ADMIN_SENHA`        | só na 1ª vez | Senha inicial do primeiro administrador                             |

`APP_HTTP_PORT` não é usada em produção.

**Regras:**

- As três senhas de banco devem ser diferentes entre si. Se não forem, o script de criação dos papéis recusa a inicialização.
- Gere senhas longas e aleatórias, por exemplo com `openssl rand -hex 32`.
- Não use `$` nas senhas: o Compose interpreta esse caractere no `.env`.
- Não copie o `.env` do desenvolvimento nem da homologação.
- Não envie o `.env` por e-mail ou chat.
- Guarde as senhas também num cofre de senhas. Sem elas, os backups não podem ser restaurados nem administrados.

**Validar a configuração sem mostrar segredos:** a opção `-q` só reporta erros, por exemplo variável obrigatória ausente.

```bash
docker compose -f compose.server.yaml config -q
```

Não use `config` sem `-q` em telas compartilhadas, porque ele imprime as senhas.

**Separação de credenciais:** cada serviço recebe somente as variáveis de que precisa.

- O backend não recebe a senha do superusuário.
- O Caddy recebe apenas o domínio.

## 4. Primeiro administrador e troca da senha inicial

**Como o primeiro administrador é criado:** no primeiro start, quando o banco ainda não tem nenhum usuário com perfil ADMINISTRADOR, o backend cria um administrador a partir de `APP_ADMIN_NOME`, `APP_ADMIN_EMAIL` e `APP_ADMIN_SENHA`. Se faltar o e-mail ou a senha, o backend não inicia e mostra no log qual variável definir.

Depois que existe um administrador, ativo ou inativo, essas variáveis são ignoradas: nenhuma conta é criada, alterada ou recriada.

**Depois do primeiro acesso:**

1. Entre no sistema com o e-mail e a senha iniciais.
2. Em **Usuários**, use **Alterar senha** no próprio administrador e defina uma senha nova, com 8 a 72 caracteres. A sessão atual continua válida, e as demais sessões desse usuário são encerradas.
3. Apague `APP_ADMIN_SENHA` do `.env`. Mantenha a linha vazia ou remova-a.
4. Recrie o backend para que ele deixe de receber o valor:

   ```bash
   docker compose -f compose.server.yaml up -d
   ```

   O Compose recria apenas os serviços cuja configuração mudou.
5. Cadastre os demais usuários pela tela **Usuários**. Não compartilhe a conta do administrador.

## 5. Papéis do PostgreSQL e migrations

**Papéis:**

| Papel                   | Uso                    | Privilégios                                                                                  |
| ----------------------- | ---------------------- | -------------------------------------------------------------------------------------------- |
| `POSTGRES_USER`         | Administração e backup | Superusuário. Não é usado pela aplicação.                                                    |
| `migracao`              | Flyway                 | Dono do schema `public` e das tabelas. Não é superusuário.                                   |
| `aplicacao`             | Backend no dia a dia   | Consultar, incluir e alterar dados. Excluir só em `clientes` e `veiculos`. Sem acesso a `flyway_schema_history`. |

**Criação dos papéis:**

- O script `postgres/init/10-papeis.sh` cria `migracao` e `aplicacao`.
- A imagem do PostgreSQL só executa esse script quando o volume `postgres_data` está **vazio**, ou seja, na primeira inicialização.

**Migrations:**

- O backend usa o perfil `prod` (`application-prod.properties`).
- Ao iniciar, o Flyway conecta como `migracao` e aplica as migrations pendentes.
- Em seguida, executa `db/callback/afterMigrate__conceder_privilegios.sql`, que reaplica os privilégios de `aplicacao`.
- A aplicação então conecta como `aplicacao`.

**O que `aplicacao` não consegue fazer:**

- alterar a estrutura do banco;
- desativar ou remover o trigger que protege o histórico das ordens de serviço;
- excluir ordens de serviço.

**Consequências práticas:**

- **Trocar as senhas no `.env` não altera as senhas no banco.** Isso vale para `POSTGRES_PASSWORD` e para as senhas `APP_DB_*` depois da criação do volume. Para trocar uma senha:
  1. Altere-a no PostgreSQL, como superusuário, com o comando `\password` do `psql`:

     ```bash
     docker compose -f compose.server.yaml exec postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
     ```

     Dentro do `psql`, use `\password aplicacao` ou `\password migracao`. A senha é pedida sem aparecer na tela.
  2. Atualize o `.env`.
  3. Recrie o backend com `docker compose -f compose.server.yaml up -d`.
- **Nunca altere migrations já aplicadas.** Toda mudança de estrutura vai numa migration nova.
- **Uma tabela nova que precise de DELETE exige ajuste no callback.** O callback concede SELECT, INSERT e UPDATE a todas as tabelas, mas DELETE só às listadas nele.
- **O mesmo `psql` serve para consultas de administração.** Use somente leitura sempre que possível.

## 6. Build e publicação das imagens

O build é feito fora da VPS, na máquina de desenvolvimento, com `scripts/publicar-imagens.sh`.

**Antes de publicar:**

- A árvore de trabalho precisa estar limpa, com tudo commitado. A versão publicada é o SHA curto do commit, com 12 caracteres.
- Rode antes as verificações descritas no README: `./mvnw test` (exige Docker), `npm test`, `npm run lint` e `npm run build`.

**Opções do script:**

```bash
# Mostra os comandos sem executar nada
scripts/publicar-imagens.sh --simular

# Constrói e exporta para ~/eletromotos-bh-imagens/eletromotos-bh-<versão>.tar.gz
scripts/publicar-imagens.sh

# Constrói, exporta e carrega as imagens na VPS (usuario@host ou alias do ~/.ssh/config)
scripts/publicar-imagens.sh --enviar usuario@vps
```

**O que o script faz:**

- Constrói `eletromotos-bh/backend:<versão>` e `eletromotos-bh/frontend:<versão>` para `linux/amd64`, com o commit registrado no rótulo `org.opencontainers.image.revision`.
- Grava o arquivo `.tar.gz` e mostra o seu `sha256sum`.
- Com `--enviar`, carrega as imagens na VPS com `docker load`, por SSH, e confirma que elas existem lá.
- A pasta de saída pode ser trocada com a variável `DIRETORIO_SAIDA`.
- O script não faz deploy. Ao final, ele informa a versão que deve ir para `APP_VERSION`.

As imagens da aplicação usam `pull_policy: never`: a VPS nunca as busca num registro. Se `APP_VERSION` apontar para uma versão que não foi carregada, o `up` falha.

## 7. Instalação (primeira vez)

1. Prepare a VPS, o DNS e o firewall (seções 1 e 2).
2. Copie para a pasta da aplicação os arquivos listados na seção 1.
3. Crie o `.env` com `chmod 600` (seção 3), incluindo `APP_ADMIN_*`.
4. Na máquina de desenvolvimento, publique as imagens:

   ```bash
   scripts/publicar-imagens.sh --enviar usuario@vps
   ```

5. Na VPS, defina `APP_VERSION` no `.env` com a versão informada pelo script.
6. Valide a configuração:

   ```bash
   docker compose -f compose.server.yaml config -q
   ```

7. Inicie os serviços:

   ```bash
   docker compose -f compose.server.yaml up -d
   ```

   A ordem de subida é garantida pelos healthchecks: postgres, backend, frontend e, por último, caddy. No primeiro start, o backend pode levar até cerca de 2 minutos: inicia a JVM, aplica as migrations e cria o administrador.
8. Acompanhe até todos os serviços com healthcheck ficarem `healthy`:

   ```bash
   docker compose -f compose.server.yaml ps
   docker compose -f compose.server.yaml logs -f backend
   ```

9. Acesse `https://<APP_DOMAIN>`, entre com o administrador e troque a senha inicial (seção 4).

## 8. Atualização

1. **Na máquina de desenvolvimento,** publique a nova versão:

   ```bash
   scripts/publicar-imagens.sh --enviar usuario@vps
   ```

2. **Veja se a versão traz migrations novas.** Compare com a versão em produção:

   ```bash
   git diff --name-only <versão-atual>..<versão-nova> -- backend/src/main/resources/db/migration
   ```

   Se houver migrations novas, faça um backup antes de continuar, com `sudo scripts/backup.sh` (seção 10), e confirme que ele terminou com "Backup concluído e validado".
3. **Atualize os arquivos de configuração,** se a versão alterou `compose.server.yaml`, `Caddyfile` ou `postgres/init/`. Copie os arquivos novos para a VPS.
4. **Anote o valor atual de `APP_VERSION`.** Ele é a versão de rollback.
5. **Troque a versão.** Altere `APP_VERSION` no `.env` e execute:

   ```bash
   docker compose -f compose.server.yaml config -q
   docker compose -f compose.server.yaml up -d
   ```

6. **Confira a saúde** dos serviços e os logs (seção 9).
7. **Mantenha as imagens da versão anterior** até ter certeza de que não precisará voltar. Só depois remova imagens antigas, uma a uma, com `docker image rm eletromotos-bh/backend:<versão> eletromotos-bh/frontend:<versão>`.

   Não use comandos de limpeza em massa, como `docker system prune` com volumes. Eles podem apagar o banco e os vídeos.

## 9. Logs, saúde e espaço em disco

**Estado e healthchecks:**

```bash
docker compose -f compose.server.yaml ps
```

O backend é verificado em `/api/status`, e o frontend pela página inicial. Para testar de fora da VPS:

```bash
curl -fsS https://<APP_DOMAIN>/api/status
```

**Logs:**

```bash
docker compose -f compose.server.yaml logs --tail=200 backend
docker compose -f compose.server.yaml logs -f caddy
```

- O Caddy registra os acessos em JSON, sem cookies, `Authorization` nem tokens CSRF.
- O Docker mantém no máximo 30 MB de log por serviço: 3 arquivos de 10 MB. Logs mais antigos são descartados.

**Espaço em disco:**

```bash
df -h
docker system df
docker system df -v
```

`docker system df -v` mostra o tamanho de cada volume. Os maiores crescimentos esperados são:

- `vistorias_data`, com os vídeos;
- `postgres_data`;
- imagens antigas da aplicação.

**Sinais de alerta:**

- serviço `unhealthy` ou reiniciando;
- erros de conexão ou de permissão no log do backend;
- falha de emissão de certificado no log do Caddy, normalmente por DNS ou porta 80/443 bloqueada;
- disco acima de 80%.

## 10. Backup, restauração e rollback

### 10.1 Como o backup funciona

Uma vez por dia, um timer do systemd executa `scripts/backup.sh`, que grava um **snapshot do restic** num armazenamento **S3 compatível, externo à VPS**. O snapshot contém:

- o **dump do PostgreSQL** em formato customizado (`pg_dump -Fc`). O dump é feito numa única transação, sem parar a aplicação, e traz schema, dados e o histórico do Flyway. A restauração não executa migrations.
- os **metadados**: data, imagem do backend em uso, última migration aplicada, hash SHA-256 do dump e lista dos vídeos.
- o **volume de vídeos** inteiro, com a estrutura e o dono dos arquivos (UID 1001).

O banco é copiado antes dos vídeos. Assim, todo vídeo citado no banco já existe no volume quando os vídeos são lidos.

**Criptografia e destino:**

- O restic criptografa tudo antes do envio (AES-256). Sem `RESTIC_PASSWORD`, os dados no armazenamento externo são ilegíveis.
- Os vídeos nunca mudam depois de gravados. Por isso, cada backup envia só os arquivos novos.
- Nenhum backup fica guardado no disco da VPS. O dump temporário é apagado ao final, com sucesso ou falha.

**Validação antes da retenção.** Qualquer falha interrompe o backup, registra a etapa no journal e em `/var/lib/eletromotos-bh/backup/ultima-falha`, e **não remove nenhum backup antigo**. As conferências, em ordem:

1. `pg_restore --list` lê o índice inteiro do dump.
2. `restic backup` termina sem erro. Um arquivo ilegível também conta como falha.
3. `restic check` verifica a estrutura do repositório.
4. O dump é lido de volta do repositório, e o hash precisa ser igual ao do original. Os metadados também são relidos.
5. Todo vídeo presente no volume precisa estar no snapshot.
6. Uma vez por semana (`BACKUP_DIA_LEITURA_AMOSTRA`), uma amostra dos dados do repositório é relida (`BACKUP_AMOSTRA_LEITURA`).

Só depois disso o snapshot recebe a etiqueta `validado` e a retenção é aplicada: 7 diários e 4 semanais, com `restic forget --prune`. A retenção **considera apenas snapshots validados**. Um snapshot incompleto ou reprovado nunca é removido automaticamente; revise-o com `--listar`. Depois da limpeza, um novo `restic check` confirma a integridade.

**Ensaio mensal de restauração.** No dia 1 de cada mês, `scripts/restaurar-backup.sh --verificar latest` restaura o snapshot validado mais recente numa área temporária e num PostgreSQL descartável, sem rede e com dados só em memória. Os papéis vêm do mesmo `postgres/init`. O ensaio confere:

- o hash do dump;
- o `pg_restore` completo;
- a versão das migrations;
- que todos os vídeos citados no banco existem;
- o dono dos arquivos.

Ele não toca na produção. Além dessa verificação automática, uma pessoa responsável faz todo mês o ensaio completo, com restauração e conferência da aplicação numa máquina isolada (seção 10.6).

**Destino fora do ar.** Se o armazenamento externo estiver inacessível, o restic tenta de novo por cerca de 15 minutos antes de desistir. Isso tolera quedas curtas do provedor. Quando ele desiste, o backup falha sem remover nada, e o timer tenta de novo no dia seguinte.

**Segurança dos scripts:**

- Antes de usar o Docker, os scripts confirmam que o PostgreSQL em execução foi criado por **este** `compose.server.yaml`. Na máquina de desenvolvimento, eles se recusam a continuar e não criam nada.
- Dois backups ou restaurações nunca rodam ao mesmo tempo, por causa de uma trava (`flock`).

**O que não está no backup:**

| Item | Por quê |
| --- | --- |
| `.env` e `backup.env` | Contêm senhas. As senhas ficam num cofre fora da VPS. |
| Certificados do Caddy | São emitidos de novo automaticamente. |
| Imagens da aplicação | São reconstruídas a partir do commit (seção 6). |
| `compose.server.yaml`, `Caddyfile`, scripts | Estão no Git. |

**Cobertura:** pode-se perder até 24 horas de dados (backup diário), com cerca de 1 mês de histórico.

### 10.2 Preparação (uma vez)

1. **Contrate o armazenamento S3 compatível** num provedor **diferente** do da VPS.
   - Crie um bucket **privado**.
   - Se o provedor oferecer, ative o **versionamento** ou o **bloqueio contra exclusão** (object lock) por cerca de 30 dias. Isso protege os backups caso a VPS seja invadida, porque a chave guardada nela permite apagar o repositório.
   - Crie uma chave de acesso restrita a esse bucket.
2. **Crie a configuração do backup:**

   ```bash
   sudo install -d -m 700 /etc/eletromotos-bh
   sudo install -m 600 backup.env.example /etc/eletromotos-bh/backup.env
   sudoedit /etc/eletromotos-bh/backup.env
   ```

   Preencha `RESTIC_REPOSITORY`, `RESTIC_PASSWORD` (`openssl rand -hex 32`), `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` e, se o provedor pedir, `AWS_DEFAULT_REGION` e `BACKUP_S3_BUCKET_LOOKUP`. Os scripts recusam o arquivo se ele não for do usuário que os executa (root) ou tiver permissão diferente de 600 ou 400.
3. **Guarde `RESTIC_PASSWORD` e as chaves do bucket num cofre de senhas fora da VPS.** Sem a senha, nenhum backup pode ser restaurado. As regras de guarda estão na seção 10.8.
4. **Com a aplicação no ar** (seção 7), baixe a imagem do restic, crie o repositório e faça o primeiro backup e o primeiro ensaio:

   ```bash
   docker compose -f compose.server.yaml --profile backup pull backup
   sudo scripts/backup.sh --inicializar
   sudo scripts/backup.sh
   sudo scripts/restaurar-backup.sh --verificar latest
   ```

5. **Instale e ative os timers.** As units supõem a aplicação em `/opt/eletromotos-bh`; ajuste os caminhos se for outra pasta.

   ```bash
   sudo cp deploy/systemd/eletromotos-backup.service deploy/systemd/eletromotos-backup.timer \
     deploy/systemd/eletromotos-verificar-backup.service deploy/systemd/eletromotos-verificar-backup.timer \
     /etc/systemd/system/
   sudo systemctl daemon-reload
   sudo systemctl enable --now eletromotos-backup.timer eletromotos-verificar-backup.timer
   ```

### 10.3 Acompanhamento

**Agenda e logs:**

```bash
systemctl list-timers 'eletromotos-*'
journalctl -u eletromotos-backup.service --since yesterday
journalctl -u eletromotos-verificar-backup.service --since '-35 days'
```

**Marcadores de estado,** em `/var/lib/eletromotos-bh/backup/`:

| Arquivo | Conteúdo |
| --- | --- |
| `ultimo-sucesso` | Data, snapshot, vídeos e versão das migrations do último backup validado. |
| `ultima-falha` | Data e etapa da última falha. |
| `ultima-verificacao` | Resultado do último ensaio de restauração. |

Um backup está atrasado quando `ultimo-sucesso` tem mais de 26 horas. O comando abaixo não mostra nada nesse caso:

```bash
sudo find /var/lib/eletromotos-bh/backup/ultimo-sucesso -mmin -1560
```

**Snapshots existentes:**

```bash
sudo scripts/restaurar-backup.sh --listar
```

**Backup interrompido.** Se o backup for interrompido no meio, por queda de energia, reinício ou processo encerrado, nenhum snapshot é criado e nada é removido. O restic, porém, deixa uma trava no repositório.

- A execução agendada do dia seguinte ignora essa trava sozinha, porque ela já terá mais de 30 minutos.
- Para rodar um backup manual antes disso, confirme que nenhum outro backup ou restauração está em andamento (`systemctl status eletromotos-backup.service`) e remova a trava:

  ```bash
  sudo scripts/backup.sh --remover-travas
  ```

### 10.4 Restauração do banco e dos vídeos

Banco e vídeos são sempre restaurados **juntos, do mesmo snapshot**. O script só restaura em **destino vazio**:

- o volume do PostgreSQL recém-criado, que já recebeu os papéis `migracao` e `aplicacao` do `postgres/init`;
- o volume de vídeos sem arquivos;
- backend, frontend e caddy parados.

O script não apaga dados nem para serviços: esses passos são manuais.

**Antes de qualquer restauração:**

1. **Interrompa os timers do backup e da verificação** com o procedimento de emergência da seção 10.7. Assim, backups do estado com problema não entram na retenção no lugar dos bons, e nenhuma execução agendada disputa a trava com a restauração.
2. **Escolha o snapshot.** Use `--listar`. Prefira snapshots com a etiqueta `validado`, de antes do problema.
3. **Confirme que o snapshot pode ser restaurado:**

   ```bash
   sudo scripts/restaurar-backup.sh --verificar <snapshot>
   ```

**Caso A: VPS nova ou volumes perdidos.**

1. Prepare a VPS, os arquivos, o `.env` e o `backup.env` (seções 1 a 3 e 10.2).
   - As senhas de banco do `.env` podem ser novas: o dump não contém senhas de papéis.
   - Use a mesma `RESTIC_PASSWORD` e as chaves do bucket guardadas no cofre.
2. Publique as imagens da versão indicada em `imagem_backend` nos metadados, ou de uma versão mais nova (seção 6).
3. Suba **apenas** o PostgreSQL, que cria o volume e os papéis:

   ```bash
   docker compose -f compose.server.yaml up -d postgres
   ```

4. Restaure. O script pede que você digite `RESTAURAR`:

   ```bash
   sudo scripts/restaurar-backup.sh --restaurar <snapshot>
   ```

5. Ajuste `APP_VERSION` no `.env` conforme indicado ao final e suba tudo:

   ```bash
   docker compose -f compose.server.yaml up -d
   ```

   As variáveis `APP_ADMIN_*` são ignoradas, porque o banco restaurado já tem administrador.
6. Confira a saúde e os logs (seção 9) e reative os timers (seção 10.7, "Reativação").

**Caso B: mesma VPS, dados danificados.** É preciso substituir os volumes atuais. **Isso apaga o banco e os vídeos atuais.** Faça só com o snapshot já verificado e, se possível, guarde antes uma cópia do estado atual, mesmo danificado:

1. Copie o estado atual. O dump fica fora do backup e deve ser apagado depois da análise:

   ```bash
   docker compose -f compose.server.yaml exec -T postgres sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc' | sudo tee /var/lib/eletromotos-bh/estado-antes-restauracao.dump > /dev/null
   sudo chmod 600 /var/lib/eletromotos-bh/estado-antes-restauracao.dump
   ```

2. Pare os serviços e remova **somente** os dois volumes de dados:

   ```bash
   docker compose -f compose.server.yaml down
   docker volume rm eletromotos-bh_postgres_data eletromotos-bh_vistorias_data
   ```

   O prefixo é o nome da pasta da aplicação (seção 1). Confira com `docker volume ls`. Nunca use `down -v`, que também apagaria os certificados.
3. Siga o caso A a partir do passo 3.

### 10.5 Rollback de versão

**Rollback sem restaurar backup.** Use quando a versão nova **não** aplicou migrations:

1. Volte `APP_VERSION` no `.env` para a versão anterior, cujas imagens ainda estão na VPS.
2. Execute `docker compose -f compose.server.yaml up -d`.
3. Se `compose.server.yaml` ou `Caddyfile` também mudaram, restaure as cópias anteriores desses arquivos.

**Quando o rollback exige restaurar o backup (seção 10.4, caso B):**

- **A versão nova aplicou migrations que a versão anterior não aceita.** Exemplos: uma coluna removida ou renomeada, ou uma restrição nova. Ao iniciar, o Hibernate valida a estrutura e a versão antiga deixa de subir. O Flyway não desfaz migrations.
- **Uma migration ou um defeito da versão nova alterou ou corrompeu dados.**
- **O volume `postgres_data` ou `vistorias_data` foi perdido ou danificado.**

Nesses casos, use o snapshot feito **antes** da atualização (seção 8, passo 2). Os dados gravados depois dele se perdem.

Migrations que apenas acrescentam algo, como uma tabela nova ou uma coluna opcional, normalmente permitem voltar a versão sem restauração. Mesmo assim, confirme no log que o backend antigo iniciou sem erro.

### 10.6 Ensaio mensal de restauração

A verificação automática do dia 1 (seção 10.1) prova que o snapshot pode ser lido e restaurado. O ensaio mensal vai além: uma pessoa responsável restaura banco e vídeos numa **máquina isolada**, sobe a aplicação sobre esses dados e confere as telas. Faça o ensaio na primeira semana de cada mês, depois da verificação automática.

> **O ensaio nunca usa os volumes reais de produção como destino.**
>
> - Ele é feito numa **máquina de ensaio** separada: uma VPS temporária ou uma máquina virtual criada só para isso.
> - Ele nunca é feito na VPS de produção, nem na pasta do projeto da máquina de desenvolvimento.
> - Na VPS de produção, `scripts/restaurar-backup.sh --restaurar` só é usado numa restauração real (seção 10.4), nunca num ensaio.
> - Na VPS de produção, o ensaio só lê: `--listar`, os marcadores de estado e os timers.
>
> `--verificar` não grava em nenhum volume: usa uma pasta temporária e um PostgreSQL descartável, sem rede e com dados só em memória.

**Cuidados com a máquina de ensaio:**

- **Ela recebe dados reais de clientes.** Mantenha o acesso restrito à pessoa responsável e libere apenas o SSH no firewall. A aplicação não fica exposta: é acessada por túnel SSH, e o Caddy não é iniciado.
- **Nunca rode `scripts/backup.sh` nem instale os timers nela.** Ela usa o mesmo repositório e o mesmo `BACKUP_HOST` da produção. Um backup feito ali entraria na retenção da produção e poderia tirar dela um snapshot bom.

#### Checklist de pré-requisitos

- [ ] **Produção em dia.** Na VPS de produção, `sudo cat /var/lib/eletromotos-bh/backup/ultima-verificacao` mostra `resultado=ok` com data deste mês. O backup não está atrasado (seção 10.3).
- [ ] **Máquina de ensaio separada da produção** e da máquina de desenvolvimento:
  - mesmos requisitos da seção 1;
  - memória livre de pelo menos 4 GB, porque o ensaio sobe o PostgreSQL descartável junto com o backend;
  - disco para os vídeos, duas cópias do dump e as imagens;
  - Docker com o plugin Compose;
  - saída para o armazenamento S3.
- [ ] **Arquivos da seção 1 copiados** para uma pasta chamada `eletromotos-bh`, por exemplo `/opt/eletromotos-bh`. Não copie `.env` nem `backup.env` da produção.
- [ ] **Imagens disponíveis.** O arquivo `~/eletromotos-bh-imagens/eletromotos-bh-<versão>.tar.gz` existe na máquina de desenvolvimento, para a versão em produção. Se o ensaio usar um snapshot antigo, ele precisa existir também para a versão desse snapshot.
- [ ] **Credenciais tiradas do cofre:**
  - a `RESTIC_PASSWORD`;
  - uma **chave S3 temporária só para o ensaio**, restrita ao bucket (seção 10.8).
- [ ] **Responsável definido** e o registro de evidência aberto (modelo no fim desta seção).

#### Escolha do snapshot

- **Na maioria dos meses,** use o snapshot `validado` mais recente.
- **Em janeiro, abril, julho e outubro,** use o snapshot `validado` **mais antigo** da lista. Isso prova que o histórico guardado pela retenção também pode ser restaurado.
- **Nunca escolha um snapshot sem a etiqueta `validado`.**

A lista pode ser vista na VPS de produção ou já na máquina de ensaio (passo 5 abaixo):

```bash
sudo scripts/restaurar-backup.sh --listar
```

Anote o ID de 8 caracteres.

#### Execução (na máquina de ensaio)

Todos os comandos rodam na pasta da aplicação da **máquina de ensaio**.

1. **Confirme que está na máquina certa.** O nome deve ser o da máquina de ensaio, e não deve existir nenhum volume `eletromotos-bh_*`:

   ```bash
   hostname
   docker volume ls
   ```

2. **Crie o `.env`** como na seção 3, com `chmod 600`:
   - **Senhas de banco novas,** geradas para o ensaio. O dump não contém senhas de papéis.
   - **`APP_DOMAIN=ensaio.invalid`.** O Caddy não é iniciado, mas o Compose exige a variável.
   - **`APP_VERSION`:** por enquanto, a versão em produção. Ela será conferida no passo 6.
   - **`APP_ADMIN_*` vazias.**

   Valide com `docker compose -f compose.server.yaml config -q`.
3. **Crie o `backup.env`** como na seção 10.2, passo 2:
   - `RESTIC_REPOSITORY` e `BACKUP_HOST` iguais aos da produção;
   - a `RESTIC_PASSWORD` do cofre;
   - a chave S3 temporária do ensaio.
4. **Carregue as imagens e suba apenas o PostgreSQL.** O primeiro comando roda na máquina de desenvolvimento; os outros, na máquina de ensaio:

   ```bash
   # na máquina de desenvolvimento
   gunzip -c ~/eletromotos-bh-imagens/eletromotos-bh-<versão>.tar.gz | ssh usuario@maquina-de-ensaio docker load
   ```

   ```bash
   # na máquina de ensaio
   docker compose -f compose.server.yaml --profile backup pull backup
   docker compose -f compose.server.yaml up -d postgres
   ```

5. **Verifique a integridade** do snapshot escolhido. Guarde a saída como evidência:

   ```bash
   sudo scripts/restaurar-backup.sh --verificar <snapshot> 2>&1 | tee ~/ensaio-verificar.log
   ```

   - **Resultado esperado:** "Verificação concluída: o snapshot … pode ser restaurado."
   - **Anote dos metadados exibidos:** `data_utc`, `imagem_backend`, `versao_flyway` e `videos_arquivos`.
   - **Se houver qualquer linha `FALHA`,** pare. Registre o resultado como reprovado e vá para o encerramento.
6. **Confira a versão.** O `APP_VERSION` do `.env` deve ser a versão de `imagem_backend`, o texto depois de `eletromotos-bh/backend:`.
   - Se for diferente, corrija o `.env` e carregue as imagens dessa versão (passo 4).
   - Usar a mesma versão garante que o backend não aplique migrations no banco restaurado.
7. **Restaure banco e vídeos** no PostgreSQL e no volume da máquina de ensaio, que estão vazios. O script pede que você digite `RESTAURAR`:

   ```bash
   sudo scripts/restaurar-backup.sh --restaurar <snapshot> 2>&1 | tee ~/ensaio-restaurar.log
   ```

   - **Resultado esperado:** "Restauração concluída".
   - **Com qualquer `FALHA`,** não suba a aplicação. Registre e vá para o encerramento.
8. **Suba a aplicação sem o Caddy:**

   ```bash
   docker compose -f compose.server.yaml up -d backend frontend
   docker compose -f compose.server.yaml ps
   ```

#### Validação da aplicação

1. **Saúde:** `backend` e `frontend` ficam `healthy`. Com 1 vCPU, isso pode levar cerca de 2 minutos.
2. **Migrations:** o log do backend deve dizer que o schema está atualizado ("is up to date. No migration necessary"). Uma migration aplicada indica que a versão da aplicação não é a do backup. Registre isso como desvio.

   ```bash
   docker compose -f compose.server.yaml logs backend | grep -iE 'schema|migration'
   ```

3. **Acesso por túnel SSH.** O frontend não publica portas. Descubra o endereço dele na rede `borda`, que é a linha terminada em `_borda`:

   ```bash
   docker inspect -f '{{range $rede, $c := .NetworkSettings.Networks}}{{$rede}} {{$c.IPAddress}}{{println}}{{end}}' \
     "$(docker compose -f compose.server.yaml ps -q frontend)"
   ```

   Na máquina da pessoa responsável, abra o túnel e acesse `http://localhost:8080`:

   ```bash
   ssh -N -L 127.0.0.1:8080:<endereço-borda>:80 usuario@maquina-de-ensaio
   ```

   Os navegadores atuais aceitam o cookie de sessão seguro em `http://localhost`.
4. **Conferência nas telas,** com a conta da própria pessoa responsável:
   - [ ] o login funciona;
   - [ ] as listas de clientes, veículos, agendamentos e ordens de serviço abrem;
   - [ ] a quantidade de registros bate com as contagens por tabela da saída do passo 7, por amostragem;
   - [ ] a OS mais recente anterior à `data_utc` do snapshot existe, com os dados esperados;
   - [ ] um vídeo de entrada e um de saída abrem ou são baixados sem erro.

   **Não altere dados no ensaio:** só consulte.
5. **Preencha o registro de evidência.**

#### Encerramento

- [ ] **Feche o túnel SSH.**
- [ ] **Copie as evidências** (`~/ensaio-verificar.log` e `~/ensaio-restaurar.log`) para fora da máquina de ensaio, junto com o registro. Elas trazem contagens e metadados, sem dados de clientes.
- [ ] **Destrua a máquina de ensaio inteira, com o disco,** no painel do provedor ou do virtualizador. Ela contém dados reais de clientes e a `RESTIC_PASSWORD`.
  - Se a destruição não puder ser imediata, apague antes `/etc/eletromotos-bh/backup.env` e o `.env` dessa máquina.
  - Não reaproveite essa máquina para outra finalidade.
- [ ] **Revogue a chave S3 temporária do ensaio** no painel do provedor.
- [ ] **Na VPS de produção, confirme que os timers continuam ativos.** Esse comando só lê:

  ```bash
  systemctl list-timers 'eletromotos-*'
  ```

- [ ] **Se o ensaio for reprovado,** trate como incidente:
  - verifique o snapshot validado anterior com `--verificar`;
  - corrija a causa;
  - repita o ensaio antes do fim do mês.

#### Registro de evidência

Guarde um registro por ensaio **fora da VPS de produção e fora da máquina de ensaio**, por exemplo no arquivo de documentos da empresa. Junte os dois logs. Não anote senhas, chaves ou dados de clientes.

```text
Ensaio de restauração — EletroMotos BH
Data do ensaio:                 AAAA-MM-DD  (início HH:MM, fim HH:MM)
Responsável:                    <nome>
Máquina de ensaio:              <provedor/VM e identificação>
Snapshot:                       <ID de 8 caracteres>   data_utc: <data do snapshot>
Motivo da escolha:              mais recente | mais antigo (trimestral)
Versão da aplicação:            <imagem_backend>   migrations: V<versao_flyway>
Vídeos no backup:               <videos_arquivos>
Verificação (--verificar):      APROVADA | REPROVADA (<linhas FALHA>)
Restauração (--restaurar):      APROVADA | REPROVADA | NÃO EXECUTADA
Aplicação (saúde e telas):      APROVADA | REPROVADA (<o que falhou>)
Resultado final:                APROVADO | REPROVADO
Desvios e ações:                <texto ou "nenhum">
Encerramento:                   máquina destruída em <data>; chave S3 revogada em <data>
```

### 10.7 Interrupção de emergência dos timers

Use este procedimento **antes de qualquer restauração na VPS de produção** (seção 10.4), ou quando houver suspeita de dados corrompidos ou apagados. Ele evita dois problemas:

- backups do estado com problema entrarem na retenção no lugar dos bons;
- uma execução agendada disputar a trava com a restauração, que então seria recusada.

Todos os passos são na VPS de produção.

1. **Desative os dois timers.** `disable --now` para o timer e impede que ele volte sozinho num reinício da VPS. `stop` sozinho não impede.

   ```bash
   sudo systemctl disable --now eletromotos-backup.timer eletromotos-verificar-backup.timer
   ```

2. **Veja se há uma execução em andamento.** O resultado esperado é `inactive` para os dois:

   ```bash
   systemctl is-active eletromotos-backup.service eletromotos-verificar-backup.service
   ```

   Se algum aparecer como `activating`:
   - **Prefira aguardar o fim:** `journalctl -fu eletromotos-backup.service`. A verificação nunca altera o repositório.
   - **Interrompa o backup só se o problema nos dados for antigo,** de vários dias, e um backup novo ameaçar tirar da retenção um snapshot bom:

     ```bash
     sudo systemctl stop eletromotos-backup.service
     ```

     A interrupção não remove nenhum snapshot. Confira se sobrou algum container do restic. Se sobrar, aguarde alguns minutos até ele terminar:

     ```bash
     docker ps --filter name=backup-run --filter name=restauracao-run
     ```

     Depois, remova a trava deixada no repositório:

     ```bash
     sudo scripts/backup.sh --remover-travas
     ```

3. **Confirme.** Os dois timers devem aparecer como `disabled`, sem próxima execução:

   ```bash
   systemctl is-enabled eletromotos-backup.timer eletromotos-verificar-backup.timer
   systemctl list-timers --all 'eletromotos-*'
   ```

4. **Registre** a hora, quem interrompeu e o motivo.

**Reativação.** Depois que a restauração for concluída e a aplicação estiver saudável:

1. Faça um backup manual e confirme que ele termina com "Backup concluído e validado":

   ```bash
   sudo scripts/backup.sh
   ```

2. Reative os timers:

   ```bash
   sudo systemctl enable --now eletromotos-backup.timer eletromotos-verificar-backup.timer
   systemctl list-timers 'eletromotos-*'
   ```

Por causa de `Persistent=true`, um timer reativado pode executar logo em seguida a execução perdida. Isso é esperado.

Numa VPS nova (seção 10.4, caso A), os timers ainda não existem. Instale-os pela seção 10.2, passo 5.

### 10.8 Proteção da senha do restic, das credenciais S3 e dos backups externos

**Senha do restic (`RESTIC_PASSWORD`).** É a única chave que decifra os backups.

- **Perder a senha** significa perder todos os backups.
- **Se ela vazar junto com o acesso ao bucket,** banco e vídeos ficam legíveis, inclusive os dados pessoais dos clientes.

Onde ela fica:

- **Na VPS,** somente em `/etc/eletromotos-bh/backup.env`, do root, com permissão 600. Os scripts recusam outra permissão. Edite com `sudoedit` e não exiba o arquivo em telas compartilhadas.
- **Fora da VPS,** num cofre de senhas a que pelo menos **duas pessoas** tenham acesso, por exemplo o responsável pela empresa e o responsável técnico. Assim, a saída de uma pessoa não torna os backups irrecuperáveis. Uma cópia em papel, lacrada e guardada em cofre físico, é uma proteção adicional.
- **Na máquina de ensaio,** só durante o ensaio. A máquina é destruída ao final.

Onde ela nunca deve aparecer: Git, `.env` do projeto, e-mail, chat, chamados, capturas de tela, o registro de evidência e o próprio backup.

**Troca da senha.** Troque quando alguém com acesso deixar a equipe ou houver suspeita de vazamento. O restic aceita várias senhas no mesmo repositório.

1. Acrescente a nova senha. O comando pede a nova senha duas vezes:

   ```bash
   sudo bash -c 'set -a; . /etc/eletromotos-bh/backup.env; set +a;
     docker compose -f compose.server.yaml --profile backup run --rm --no-deps backup \
       -o s3.bucket-lookup="$BACKUP_S3_BUCKET_LOOKUP" key add'
   ```

2. Atualize `RESTIC_PASSWORD` no `backup.env` e no cofre.
3. Confirme o acesso com a nova senha: `sudo scripts/restaurar-backup.sh --verificar latest`.
4. Remova a senha antiga. Use o mesmo comando do passo 1, trocando `key add` por:
   - `key list`, para identificar a chave antiga;
   - `key remove <id-da-chave-antiga>`, para removê-la.

A troca **não recriptografa os dados.** Se a senha antiga **e** uma cópia do repositório podem ter vazado juntas:

- crie um repositório novo, com outra senha (seção 10.2);
- mantenha o antigo só até o novo ter histórico suficiente;
- depois, apague o antigo no painel do provedor.

**Credenciais S3:**

- **Chave da produção.** Fica só no `backup.env` da VPS e no cofre, e é restrita ao bucket do backup. Ela precisa listar, ler, gravar e apagar objetos, porque a retenção remove snapshots antigos.
- **Chave do ensaio.** É uma chave separada e temporária, criada para cada ensaio, restrita ao mesmo bucket e revogada no encerramento. Ela não pode ser só de leitura, porque os scripts criam e removem travas no repositório.
- **Conta do provedor de armazenamento:**
  - login próprio, diferente do usado no provedor da VPS;
  - autenticação em dois fatores, com os códigos de recuperação no cofre;
  - forma de pagamento sempre válida e alerta de cobrança. Uma conta suspensa por falta de pagamento pode ter os dados apagados.
- **Em caso de vazamento:**
  - revogue a chave no painel;
  - crie outra;
  - atualize o `backup.env` e o cofre;
  - execute `sudo scripts/backup.sh` para confirmar o acesso.

**Backups externos:**

- **Provedor.** O armazenamento fica num provedor **diferente** do da VPS, num bucket **privado**, sem links públicos.
- **Proteção contra exclusão.** Mantenha o versionamento ou o bloqueio contra exclusão (object lock) por cerca de 30 dias (seção 10.2). Isso protege o histórico mesmo se a chave da produção for usada por um invasor para apagar o repositório. Os objetos retidos aumentam o custo de armazenamento.
- **Criptografia.** O restic criptografa os dados antes do envio. O provedor só guarda conteúdo cifrado.
- **Restaurações.** Não baixe o repositório para computadores pessoais. Restaure apenas pelos scripts, na VPS de produção (seção 10.4) ou na máquina de ensaio (seção 10.6).
- **Conferência mensal.** No ensaio mensal, confira no painel do provedor se o tamanho do bucket evolui de forma coerente e se não há exclusões inesperadas.

## 11. Estratégia de atualização das imagens e digests

**Onde as imagens estão fixadas:** todas as imagens de terceiros usam versão exata e digest (`imagem:versão@sha256:...`), para que um build ou um `up` nunca troque o software sem aviso.

| Imagem                    | Onde está fixada                                  |
| ------------------------- | ------------------------------------------------- |
| `eclipse-temurin` (JDK/JRE) | `backend/Dockerfile`                            |
| `node` e `nginx`          | `frontend/Dockerfile`                             |
| `postgres`                | `compose.server.yaml`, `compose.prod.yaml`, `compose.yaml` |
| `caddy`                   | `compose.server.yaml`                             |
| `restic`                  | `compose.server.yaml` (serviços `backup` e `restauracao`) |
| `seaweedfs` (S3 de teste) | `compose.backup-teste.yaml` (somente testes)      |

**Quando atualizar:** uma vez por mês e sempre que houver aviso de segurança dessas imagens.

**Como atualizar:**

1. Escolha a nova versão **na mesma linha**. Exemplos: `postgres:17.x`, `caddy:2.x`, `nginx:1.x`, `node:22.x`, `eclipse-temurin:21.x`.
2. Obtenha o digest publicado para a tag:

   ```bash
   docker buildx imagetools inspect <imagem>:<versão>
   ```

   Use o digest de `Digest:`, que vale para todas as plataformas.
3. Atualize `versão@sha256:digest` nos arquivos da tabela.
4. Valide e teste na homologação (`compose.prod.yaml`) e rode os testes.
5. Faça o commit.
6. Publique e atualize a produção (seções 6 e 8):
   - Mudança em `Dockerfile`: exige nova versão das imagens da aplicação.
   - Mudança só em `postgres` ou `caddy` no `compose.server.yaml`: basta copiar o arquivo novo para a VPS e executar `up -d`. A imagem nova é baixada do Docker Hub.

**Regras:**

- **PostgreSQL.** Atualizações dentro da versão principal 17 podem ser feitas trocando a imagem. Mudar a versão principal (17 → 18) exige dump e restauração planejados, porque o volume não é compatível.
- **Homologação.** `compose.yaml` e `compose.prod.yaml` estão hoje em `postgres:17.11`, fixados pelo digest da imagem local, enquanto a produção usa `17.12`. Alinhe essas versões numa próxima atualização.
- **Volume do Caddy.** Não apague `caddy_data` ao atualizar o Caddy.

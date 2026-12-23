# EletroMotos BH

Sistema web de gestão da EletroMotos BH, oficina especializada em veículos de mobilidade elétrica. Ele organiza o atendimento do agendamento à entrega: clientes, veículos, mecânicos, ordens de serviço e vídeos de vistoria do veículo na entrada e na saída.

## Funcionalidades

**Cadastros**

- Clientes e veículos vinculados a cada cliente. Clientes e veículos com histórico de atendimento não podem ser excluídos.
- Mecânicos, com ativação e inativação. Mecânicos inativos deixam de receber agendamentos.
- Usuários com três perfis: administrador, atendimento e mecânico. Um usuário mecânico fica vinculado ao cadastro do mecânico correspondente.

**Atendimento**

- Agendamento de serviços, com distribuição automática entre os mecânicos ativos por rodízio.
- Cancelamento de agendamentos com registro do motivo.
- Recebimento do veículo, com vídeo de vistoria de entrada, que abre a ordem de serviço.

**Ordem de serviço**

1. Em diagnóstico: registro do diagnóstico e do orçamento.
2. Aguardando aprovação: registro da decisão do cliente sobre o orçamento.
3. Orçamento aprovado: a ordem segue para execução. Orçamento reprovado: o veículo aguarda devolução.
4. Em execução e concluído.
5. Entregue: registrada com o vídeo de vistoria de saída.

Cada etapa registra o usuário responsável e o horário. Um trigger no banco impede a exclusão de ordens de serviço e a alteração dos dados de etapas já registradas, inclusive em acessos feitos por fora da aplicação.

**Vídeos de vistoria**

- Formatos MP4, WebM e MOV, com até 100 MB por arquivo.
- Ficam fora do banco, num diretório ou volume próprio, e são entregues pela API somente a usuários autenticados.

**Acesso**

- Autenticação por sessão HTTP, com proteção CSRF.
- Limite de tentativas de login por e-mail e por IP.
- Gestão de usuários e de mecânicos restrita ao administrador.
- Redefinição de senha dos usuários pelo administrador.

## Tecnologias

| Camada | Tecnologias |
| --- | --- |
| Backend | Java 21, Spring Boot 4, Spring Web MVC, Spring Data JPA, Spring Security, Bean Validation, Maven |
| Frontend | React 19, JavaScript, Vite, CSS |
| Banco de dados | PostgreSQL 17, Flyway |
| Testes | JUnit, Spring Boot Test, Testcontainers; `node:test` no frontend |
| Infraestrutura | Docker, Docker Compose, Nginx, Caddy, restic, systemd |

## Arquitetura

- **Frontend.** Aplicação de página única (SPA) em React. Em produção, é servido pelo Nginx, que também encaminha as chamadas `/api/` ao backend. No desenvolvimento, o servidor do Vite faz esse encaminhamento para `localhost:8080`.
- **Backend.** API REST em Spring Boot, organizada por domínio: `cliente`, `veiculo`, `mecanico`, `agendamento`, `ordemservico`, `usuario` e `auth`.
- **Banco.** As regras de negócio ficam nos serviços. O esquema do banco é versionado por migrations do Flyway, e o Hibernate apenas valida o mapeamento.
- **Produção.** O Caddy recebe o tráfego HTTPS e o repassa ao Nginx. Backend e PostgreSQL ficam numa rede interna, sem acesso à internet. O backup diário do banco e dos vídeos é enviado, criptografado, a um armazenamento externo. Os detalhes estão em [docs/producao.md](docs/producao.md).

## Estrutura do projeto

```text
eletromotos-bh/
├── backend/
│   ├── src/main/java/            código da API, por domínio
│   ├── src/main/resources/
│   │   ├── db/migration/         migrations do Flyway
│   │   └── db/callback/          privilégios do banco reaplicados após as migrations (produção)
│   ├── src/test/                 testes de integração e de unidade
│   ├── Dockerfile
│   └── pom.xml
├── frontend/
│   ├── src/                      páginas, componentes, serviços da API e utilitários
│   ├── nginx.conf                Nginx da imagem de produção
│   ├── Dockerfile
│   └── package.json
├── deploy/systemd/               agendamento do backup diário e do ensaio mensal de restauração
├── docs/producao.md              guia de implantação e operação
├── postgres/init/                criação dos papéis do banco de produção
├── scripts/
│   ├── publicar-imagens.sh       build e envio das imagens para o servidor
│   ├── backup.sh                 backup do banco e dos vídeos
│   ├── backup-comum.sh           funções compartilhadas pelos scripts de backup
│   └── restaurar-backup.sh       listagem, verificação e restauração de backups
├── .env.example                  modelo de configuração da aplicação
├── backup.env.example            modelo de configuração do backup
├── Caddyfile                     proxy HTTPS de produção
├── compose.yaml                  PostgreSQL do desenvolvimento local
├── compose.prod.yaml             homologação local com backend e frontend em containers
├── compose.server.yaml           produção
└── compose.backup-teste.yaml     armazenamento S3 descartável para testar o backup
```

## Requisitos

- Java 21
- Node.js 22.12 ou superior na linha 22, com npm
- Docker com o plugin Compose

## Configuração

Na raiz do projeto, crie o `.env` a partir do modelo:

```bash
cp .env.example .env
```

Variáveis usadas no ambiente local:

| Variável | Uso |
| --- | --- |
| `POSTGRES_DB` | Nome do banco |
| `POSTGRES_USER` | Usuário do PostgreSQL |
| `POSTGRES_PASSWORD` | Senha do PostgreSQL |
| `APP_ADMIN_NOME`, `APP_ADMIN_EMAIL`, `APP_ADMIN_SENHA` | Primeiro administrador, criado na inicialização quando ainda não existe nenhum |
| `APP_HTTP_PORT` | Porta da homologação local (`compose.prod.yaml`); padrão `8081` |

As demais variáveis do modelo (`APP_DB_*`, `APP_DOMAIN` e `APP_VERSION`) são usadas somente em produção.

O `.env` contém credenciais e é ignorado pelo Git. O `.env.example` deve conter apenas valores de exemplo.

## Execução local

### 1. Banco de dados

O `compose.yaml` inicia apenas o PostgreSQL, publicado em `localhost:5432`, com os dados num volume Docker.

```bash
docker compose up -d
docker compose ps
```

Aguarde o estado `healthy`. Para parar sem perder os dados, use `docker compose stop`.

Alterar a senha no `.env` depois que o banco foi criado não altera a senha já gravada no PostgreSQL.

### 2. Backend

```bash
cd backend
./mvnw spring-boot:run
```

Execute dentro da pasta `backend`, porque a aplicação lê o arquivo `../.env`.

Na inicialização, o Flyway aplica as migrations pendentes. A API fica em `http://localhost:8080`, e `http://localhost:8080/api/status` indica se ela está respondendo.

### 3. Frontend

Em outro terminal:

```bash
cd frontend
npm install
npm run dev
```

Acesse o endereço exibido pelo Vite, normalmente `http://localhost:5173`, e entre com o administrador definido no `.env`.

### Homologação com Docker Compose

O `compose.prod.yaml` constrói as imagens do backend e do frontend e as executa com o PostgreSQL. Ele usa o mesmo volume de banco do `compose.yaml`.

```bash
docker compose -f compose.prod.yaml up -d --build
docker compose -f compose.prod.yaml ps
```

A aplicação fica disponível em `http://localhost:8081` (ou na porta de `APP_HTTP_PORT`), acessível somente pela própria máquina.

Comandos úteis:

```bash
docker compose -f compose.prod.yaml logs -f
docker compose -f compose.prod.yaml down
```

O `down` para os serviços sem remover os volumes. Não use a opção `-v`, que apaga o banco e os vídeos.

## Testes e verificações

### Backend

```bash
cd backend
./mvnw test
```

Os testes exigem o Docker em execução. Cada execução cria, com o Testcontainers, um PostgreSQL descartável na mesma versão da produção e aplica nele as migrations. Os testes não leem o `.env` nem acessam o banco local.

Para gerar o pacote: `./mvnw package`.

### Frontend

```bash
cd frontend
npm test
npm run lint
npm run build
```

- `npm test`: testes da camada de API e dos utilitários.
- `npm run lint`: análise estática com ESLint.
- `npm run build`: gera os arquivos de produção em `dist/`.

## Migrations

As migrations ficam em `backend/src/main/resources/db/migration` e são aplicadas automaticamente pelo Flyway na inicialização do backend.

Uma migration já aplicada em qualquer ambiente nunca deve ser alterada. Toda mudança de estrutura deve ser feita numa nova migration, com o próximo número de versão.

## Produção

A implantação usa o `compose.server.yaml` e está descrita em [docs/producao.md](docs/producao.md). O guia cobre:

- preparação do servidor, DNS e HTTPS;
- configuração segura do `.env`;
- papéis do PostgreSQL;
- publicação das imagens e atualização de versões;
- monitoramento;
- backup, restauração, ensaio mensal de restauração e rollback.

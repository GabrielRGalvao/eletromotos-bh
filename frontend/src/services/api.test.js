// Testes da camada de API com o executor nativo do Node (node --test),
// sem dependências: fetch e document.cookie são simulados.
import { beforeEach, describe, test } from "node:test";
import assert from "node:assert/strict";

globalThis.document = { cookie: "XSRF-TOKEN=token-de-teste" };

const chamadas = [];
let respostas = [];

globalThis.fetch = async (url, opcoes = {}) => {
  chamadas.push({ url, opcoes });
  const proxima = respostas.shift();
  if (!proxima) throw new Error(`Resposta não preparada para ${url}`);
  if (proxima instanceof Error) throw proxima;
  return proxima;
};

function resposta(status, corpo) {
  const texto = corpo === undefined ? "" : JSON.stringify(corpo);
  return {
    status,
    ok: status >= 200 && status < 300,
    text: async () => texto,
    json: async () => (texto ? JSON.parse(texto) : Promise.reject(new Error("vazio"))),
  };
}

const {
  apiFetch,
  aoEncerrarSessao,
  ErroApi,
  lerResposta,
  mensagemErro,
  reiniciarControleDeSessao,
} = await import("./api.js");
const { entrar, obterSessao } = await import("./authService.js");

let avisos;
let cancelarOuvinte;

beforeEach(() => {
  chamadas.length = 0;
  respostas = [];
  avisos = 0;
  cancelarOuvinte?.();
  reiniciarControleDeSessao();
  cancelarOuvinte = aoEncerrarSessao(() => {
    avisos += 1;
  });
});

describe("sessão encerrada (401)", () => {
  test("avisa uma única vez, mesmo com várias requisições falhando juntas", async () => {
    respostas = [resposta(401, {}), resposta(401, {}), resposta(401, {})];

    await Promise.all([
      apiFetch("/api/clientes"),
      apiFetch("/api/agendamentos"),
      apiFetch("/api/ordens-servico"),
    ]);

    assert.equal(avisos, 1);
  });

  test("volta a avisar depois de um novo login", async () => {
    respostas = [
      resposta(401, {}),
      resposta(200, { id: 1, perfil: "ATENDIMENTO" }), // login
      resposta(200, { token: "x" }), // /api/auth/csrf
      resposta(401, {}),
    ];

    await apiFetch("/api/clientes");
    await entrar({ email: "a@b.c", senha: "senha-segura" });
    await apiFetch("/api/clientes");

    assert.equal(avisos, 2);
  });

  test("credencial inválida no login não é tratada como sessão encerrada", async () => {
    respostas = [resposta(401, { mensagem: "E-mail ou senha inválidos" })];

    await assert.rejects(entrar({ email: "a@b.c", senha: "errada" }), (erro) => {
      assert.equal(erro.status, 401);
      assert.equal(erro.message, "E-mail ou senha inválidos");
      return true;
    });
    assert.equal(avisos, 0);
  });

  test("/api/auth/me sem sessão devolve null sem aviso", async () => {
    respostas = [resposta(200, { token: "x" }), resposta(401, {})];

    assert.equal(await obterSessao(), null);
    assert.equal(avisos, 0);
  });

  test("403 não encerra a sessão", async () => {
    respostas = [resposta(403, {})];

    await apiFetch("/api/usuarios");

    assert.equal(avisos, 0);
  });
});

describe("mensagens por status", () => {
  async function erroDe(status, corpo) {
    try {
      await lerResposta(resposta(status, corpo));
    } catch (erro) {
      return erro;
    }
    assert.fail("deveria lançar");
  }

  test("usa a mensagem do backend e os erros por campo (400)", async () => {
    const erro = await erroDe(400, {
      mensagem: "Dados inválidos",
      campos: { nome: "Informe o nome" },
    });

    assert.ok(erro instanceof ErroApi);
    assert.equal(erro.status, 400);
    assert.equal(erro.message, "Dados inválidos");
    assert.deepEqual(erro.campos, { nome: "Informe o nome" });
  });

  test("409 mostra o motivo do bloqueio enviado pelo backend", async () => {
    const erro = await erroDe(409, {
      mensagem: "Não é possível inativar este mecânico: existe 1 agendamento pendente.",
    });

    assert.match(erro.message, /agendamento pendente/);
  });

  test("sem mensagem do backend usa a mensagem própria de cada status", async () => {
    assert.match((await erroDe(403)).message, /permissão/);
    assert.match((await erroDe(404)).message, /não foi encontrado/);
    assert.match((await erroDe(413)).message, /100 MB/);
    assert.match((await erroDe(429)).message, /Muitas tentativas/);
  });

  test("429 do login mantém a mensagem com o tempo de espera", async () => {
    const erro = await erroDe(429, {
      mensagem: "Muitas tentativas de acesso. Aguarde 15 minuto(s) e tente novamente.",
    });

    assert.match(erro.message, /15 minuto/);
  });

  test("5xx nunca expõe detalhes técnicos", async () => {
    const erro = await erroDe(500, {
      mensagem: "org.postgresql.util.PSQLException: senha do banco...",
    });

    assert.equal(erro.status, 500);
    assert.doesNotMatch(erro.message, /PSQL|senha/);
    assert.match(erro.message, /erro inesperado/);
  });

  test("falha de rede vira mensagem de conexão", () => {
    assert.match(mensagemErro(new TypeError("Failed to fetch")), /conectar ao servidor/);
  });

  test("erro desconhecido não expõe a mensagem original", () => {
    assert.match(mensagemErro(new Error("stack interno")), /erro inesperado/);
  });

  test("204 e corpo vazio devolvem null", async () => {
    assert.equal(await lerResposta(resposta(204)), null);
    assert.equal(await lerResposta(resposta(200)), null);
  });
});

describe("CSRF", () => {
  test("envia o token em métodos de escrita e não em leituras", async () => {
    respostas = [resposta(200, []), resposta(201, {})];

    await apiFetch("/api/clientes");
    await apiFetch("/api/clientes", { method: "POST", body: "{}" });

    assert.equal(chamadas[0].opcoes.headers.get("X-XSRF-TOKEN"), null);
    assert.equal(chamadas[1].opcoes.headers.get("X-XSRF-TOKEN"), "token-de-teste");
    assert.equal(chamadas[1].opcoes.credentials, "same-origin");
  });
});

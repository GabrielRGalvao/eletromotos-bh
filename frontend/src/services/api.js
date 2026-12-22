// Camada única de acesso à API: envio do token CSRF, leitura das respostas,
// mensagens de erro por situação e aviso global de sessão encerrada.

const METODOS_PROTEGIDOS = ["POST", "PUT", "PATCH", "DELETE"];

// Respostas 401 destas rotas fazem parte do próprio fluxo de autenticação
// (credenciais inválidas, verificação inicial) e não indicam sessão expirada.
const ROTAS_DE_AUTENTICACAO = ["/api/auth/login", "/api/auth/me"];

const MENSAGENS_POR_STATUS = {
  400: "Os dados enviados são inválidos. Confira os campos e tente novamente.",
  401: "Sua sessão foi encerrada. Entre novamente para continuar.",
  403: "Você não tem permissão para realizar esta operação.",
  404: "O registro solicitado não foi encontrado.",
  409: "A operação não pode ser concluída na situação atual do registro.",
  413: "O arquivo enviado excede o tamanho máximo permitido de 100 MB.",
  429: "Muitas tentativas. Aguarde alguns minutos e tente novamente.",
};

const MENSAGEM_ERRO_INTERNO =
  "Ocorreu um erro inesperado no servidor. Tente novamente em instantes.";

const MENSAGEM_SEM_CONEXAO =
  "Não foi possível conectar ao servidor. Verifique a conexão e tente novamente.";

/** Erro de uma resposta da API, com o status HTTP e os erros por campo. */
export class ErroApi extends Error {
  constructor(status, mensagem, campos = {}) {
    super(mensagem);
    this.name = "ErroApi";
    this.status = status;
    this.campos = campos;
  }
}

// ---------------------------------------------------------------------------
// Sessão encerrada: avisada uma única vez, até o próximo login.

const ouvintesSessaoEncerrada = new Set();
let sessaoEncerradaAvisada = false;

export function aoEncerrarSessao(ouvinte) {
  ouvintesSessaoEncerrada.add(ouvinte);
  return () => ouvintesSessaoEncerrada.delete(ouvinte);
}

export function reiniciarControleDeSessao() {
  sessaoEncerradaAvisada = false;
}

function avisarSessaoEncerrada() {
  if (sessaoEncerradaAvisada) return;

  sessaoEncerradaAvisada = true;
  ouvintesSessaoEncerrada.forEach((ouvinte) => ouvinte());
}

// ---------------------------------------------------------------------------
// CSRF

function lerCookie(nome) {
  const prefixo = `${nome}=`;

  for (const cookie of document.cookie.split(";")) {
    const valor = cookie.trim();

    if (valor.startsWith(prefixo)) {
      return decodeURIComponent(valor.slice(prefixo.length));
    }
  }

  return null;
}

export async function atualizarTokenCsrf() {
  const resposta = await fetch("/api/auth/csrf", {
    method: "GET",
    credentials: "same-origin",
  });

  if (!resposta.ok) {
    throw new ErroApi(
      resposta.status,
      "Não foi possível preparar a proteção de segurança. Recarregue a página.",
    );
  }

  await resposta.json();

  const token = lerCookie("XSRF-TOKEN");

  if (!token) {
    throw new ErroApi(0, "Não foi possível obter o token de segurança.");
  }

  return token;
}

// ---------------------------------------------------------------------------
// Requisições

export async function apiFetch(url, opcoes = {}) {
  const metodo = (opcoes.method || "GET").toUpperCase();
  const headers = new Headers(opcoes.headers || {});

  if (METODOS_PROTEGIDOS.includes(metodo)) {
    const token = lerCookie("XSRF-TOKEN") || (await atualizarTokenCsrf());
    headers.set("X-XSRF-TOKEN", token);
  }

  const resposta = await fetch(url, {
    ...opcoes,
    method: metodo,
    headers,
    credentials: "same-origin",
  });

  if (resposta.status === 401 && !ROTAS_DE_AUTENTICACAO.includes(url)) {
    avisarSessaoEncerrada();
  }

  return resposta;
}

/**
 * Devolve o corpo de uma resposta bem-sucedida ou lança um {@link ErroApi}
 * com a mensagem do backend; sem ela, usa uma mensagem adequada ao status.
 * Erros 5xx nunca exibem detalhes técnicos.
 */
export async function lerResposta(resposta) {
  if (resposta.ok) {
    if (resposta.status === 204) return null;

    const texto = await resposta.text();
    return texto ? JSON.parse(texto) : null;
  }

  const corpo = await resposta.json().catch(() => ({}));
  const status = resposta.status;

  if (status >= 500) {
    throw new ErroApi(status, MENSAGEM_ERRO_INTERNO);
  }

  throw new ErroApi(
    status,
    corpo.mensagem || MENSAGENS_POR_STATUS[status] || MENSAGEM_ERRO_INTERNO,
    corpo.campos || {},
  );
}

/** Mensagem para exibir ao usuário a partir de qualquer erro capturado. */
export function mensagemErro(erro) {
  if (erro instanceof ErroApi) return erro.message;
  if (erro instanceof TypeError) return MENSAGEM_SEM_CONEXAO;

  return MENSAGEM_ERRO_INTERNO;
}

/** Requisição cancelada (troca de tela ou de filtro): não deve exibir erro. */
export function foiCancelada(erro) {
  return erro?.name === "AbortError";
}

/** Corpo JSON para requisições de escrita. */
export function json(metodo, dados) {
  return {
    method: metodo,
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(dados),
  };
}

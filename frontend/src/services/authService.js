import {
  apiFetch,
  atualizarTokenCsrf,
  json,
  lerResposta,
  reiniciarControleDeSessao,
} from "./api.js";

export async function entrar(dados) {
  const usuario = await lerResposta(
    await apiFetch("/api/auth/login", json("POST", dados)),
  );

  // O login gera uma nova sessão e um novo token CSRF.
  await atualizarTokenCsrf();
  reiniciarControleDeSessao();

  return usuario;
}

/** Usuário da sessão atual, ou null quando não há sessão válida. */
export async function obterSessao() {
  await atualizarTokenCsrf();

  const resposta = await apiFetch("/api/auth/me");

  if (resposta.status === 401) {
    return null;
  }

  return lerResposta(resposta);
}

export async function sair() {
  return lerResposta(await apiFetch("/api/auth/logout", { method: "POST" }));
}

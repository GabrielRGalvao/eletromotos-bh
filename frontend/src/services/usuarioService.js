import { apiFetch, json, lerResposta } from "./api.js";

export async function listarUsuarios(signal) {
  return lerResposta(await apiFetch("/api/usuarios", { signal }));
}

export async function cadastrarUsuario(dados) {
  return lerResposta(await apiFetch("/api/usuarios", json("POST", dados)));
}

export async function atualizarUsuario(id, dados) {
  return lerResposta(
    await apiFetch(`/api/usuarios/${id}`, json("PUT", dados)),
  );
}

export async function alterarSenhaUsuario(id, senha) {
  return lerResposta(
    await apiFetch(`/api/usuarios/${id}/senha`, json("PATCH", { senha })),
  );
}

export async function alterarStatusUsuario(id, ativo) {
  return lerResposta(
    await apiFetch(`/api/usuarios/${id}/status`, json("PATCH", { ativo })),
  );
}

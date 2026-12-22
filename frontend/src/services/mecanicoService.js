import { apiFetch, json, lerResposta } from "./api.js";

export async function listarMecanicos(signal) {
  return lerResposta(await apiFetch("/api/mecanicos", { signal }));
}

export async function listarMecanicosAtivos(signal) {
  return lerResposta(
    await apiFetch("/api/mecanicos?somenteAtivos=true", { signal }),
  );
}

export async function salvarMecanico(id, nome) {
  const editando = id !== null;

  return lerResposta(
    await apiFetch(
      editando ? `/api/mecanicos/${id}` : "/api/mecanicos",
      json(editando ? "PUT" : "POST", { nome }),
    ),
  );
}

export async function alterarStatusMecanico(id, ativo) {
  return lerResposta(
    await apiFetch(`/api/mecanicos/${id}/status`, json("PATCH", { ativo })),
  );
}

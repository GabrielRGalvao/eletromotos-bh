import { apiFetch, json, lerResposta } from "./api.js";

export async function listarVeiculos(clienteId, signal) {
  return lerResposta(
    await apiFetch(
      `/api/veiculos?clienteId=${encodeURIComponent(clienteId)}`,
      { signal },
    ),
  );
}

export async function cadastrarVeiculo(veiculo) {
  return lerResposta(await apiFetch("/api/veiculos", json("POST", veiculo)));
}

export async function excluirVeiculo(id) {
  return lerResposta(
    await apiFetch(`/api/veiculos/${encodeURIComponent(id)}`, {
      method: "DELETE",
    }),
  );
}

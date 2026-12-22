import { apiFetch, json, lerResposta } from "./api.js";

export async function listarClientes(signal) {
  return lerResposta(await apiFetch("/api/clientes", { signal }));
}

export async function cadastrarCliente(cliente) {
  return lerResposta(await apiFetch("/api/clientes", json("POST", cliente)));
}

export async function atualizarCliente(id, cliente) {
  return lerResposta(
    await apiFetch(`/api/clientes/${id}`, json("PUT", cliente)),
  );
}

export async function excluirCliente(id) {
  return lerResposta(
    await apiFetch(`/api/clientes/${id}`, { method: "DELETE" }),
  );
}

import { apiFetch, json, lerResposta } from "./api.js";

export async function listarAgendamentos(data = "", busca = "", signal) {
  const parametros = new URLSearchParams();

  if (data) parametros.set("data", data);
  if (busca) parametros.set("busca", busca);

  const consulta = parametros.toString();

  return lerResposta(
    await apiFetch(`/api/agendamentos${consulta ? `?${consulta}` : ""}`, {
      signal,
    }),
  );
}

export async function cadastrarAgendamento(agendamento) {
  return lerResposta(
    await apiFetch("/api/agendamentos", json("POST", agendamento)),
  );
}

export async function cancelarAgendamento(id, motivo) {
  return lerResposta(
    await apiFetch(
      `/api/agendamentos/${id}/cancelar`,
      json("PATCH", { motivo: motivo.trim() }),
    ),
  );
}

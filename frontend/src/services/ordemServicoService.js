import { apiFetch, json, lerResposta } from "./api.js";

export async function listarOrdensServico(signal) {
  return lerResposta(await apiFetch("/api/ordens-servico", { signal }));
}

export async function receberAgendamento(agendamentoId, dados, video) {
  const formulario = new FormData();

  formulario.append(
    "dados",
    new Blob([JSON.stringify(dados)], { type: "application/json" }),
  );

  if (video) {
    formulario.append("video", video);
  }

  return lerResposta(
    await apiFetch(`/api/ordens-servico/receber-agendamento/${agendamentoId}`, {
      method: "POST",
      body: formulario,
    }),
  );
}

export async function registrarDiagnostico(ordemServicoId, dados) {
  return lerResposta(
    await apiFetch(
      `/api/ordens-servico/${ordemServicoId}/diagnostico`,
      json("PATCH", dados),
    ),
  );
}

export async function registrarDecisaoOrcamento(ordemServicoId, dados) {
  return lerResposta(
    await apiFetch(
      `/api/ordens-servico/${ordemServicoId}/decisao-orcamento`,
      json("PATCH", dados),
    ),
  );
}

export async function iniciarExecucao(ordemServicoId) {
  return lerResposta(
    await apiFetch(`/api/ordens-servico/${ordemServicoId}/iniciar-execucao`, {
      method: "PATCH",
    }),
  );
}

export async function concluirOrdemServico(ordemServicoId, dados) {
  return lerResposta(
    await apiFetch(
      `/api/ordens-servico/${ordemServicoId}/concluir`,
      json("PATCH", dados),
    ),
  );
}

export async function registrarEntrega(ordemServicoId, entreguePor, video) {
  const formulario = new FormData();

  formulario.append("entreguePor", entreguePor.trim());

  if (video) {
    formulario.append("video", video);
  }

  return lerResposta(
    await apiFetch(`/api/ordens-servico/${ordemServicoId}/entrega`, {
      method: "POST",
      body: formulario,
    }),
  );
}

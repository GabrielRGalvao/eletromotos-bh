import { apiFetch } from "./api";

async function lerResposta(resposta) {
  if (!resposta.ok) {
    const dados = await resposta.json().catch(() => ({}));

    const erro = new Error(
      dados.mensagem || "Não foi possível completar a operação.",
    );

    erro.campos = dados.campos || {};
    throw erro;
  }

  if (resposta.status === 204) {
    return null;
  }

  return resposta.json();
}

export async function listarUsuarios(signal) {
  const resposta = await apiFetch("/api/usuarios", { signal });
  return lerResposta(resposta);
}

export async function listarMecanicosParaUsuarios(signal) {
  const resposta = await apiFetch("/api/mecanicos?somenteAtivos=true", {
    signal,
  });

  return lerResposta(resposta);
}

export async function cadastrarUsuario(dados) {
  const resposta = await apiFetch("/api/usuarios", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
    },
    body: JSON.stringify(dados),
  });

  return lerResposta(resposta);
}

export async function atualizarUsuario(id, dados) {
  const resposta = await apiFetch(`/api/usuarios/${id}`, {
    method: "PUT",
    headers: {
      "Content-Type": "application/json",
    },
    body: JSON.stringify(dados),
  });

  return lerResposta(resposta);
}

export async function alterarSenhaUsuario(id, senha) {
  const resposta = await apiFetch(`/api/usuarios/${id}/senha`, {
    method: "PATCH",
    headers: {
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ senha }),
  });

  return lerResposta(resposta);
}

export async function alterarStatusUsuario(id, ativo) {
  const resposta = await apiFetch(`/api/usuarios/${id}/status`, {
    method: "PATCH",
    headers: {
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ ativo }),
  });

  return lerResposta(resposta);
}

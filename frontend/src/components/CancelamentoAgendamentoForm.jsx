import { useState } from "react";
import { cancelarAgendamento } from "../services/agendamentoService";
import { mensagemErro } from "../services/api";

const TAMANHO_MAXIMO_MOTIVO = 500;

export default function CancelamentoAgendamentoForm({ agendamento, onCancelado }) {
  const [aberto, setAberto] = useState(false);
  const [motivo, setMotivo] = useState("");
  const [salvando, setSalvando] = useState(false);
  const [erro, setErro] = useState("");

  const idCampo = `motivo-cancelamento-${agendamento.id}`;

  function fechar() {
    setAberto(false);
    setMotivo("");
    setErro("");
  }

  async function confirmar(evento) {
    evento.preventDefault();

    if (salvando) return;

    const texto = motivo.trim();

    if (!texto) {
      setErro("Informe o motivo do cancelamento.");
      return;
    }

    if (texto.length > TAMANHO_MAXIMO_MOTIVO) {
      setErro(`O motivo deve ter no máximo ${TAMANHO_MAXIMO_MOTIVO} caracteres.`);
      return;
    }

    setSalvando(true);
    setErro("");

    try {
      const cancelado = await cancelarAgendamento(agendamento.id, texto);
      onCancelado(cancelado);
    } catch (error) {
      setErro(error.campos?.motivo || mensagemErro(error));
    } finally {
      setSalvando(false);
    }
  }

  if (!aberto) {
    return (
      <div className="acoes-formulario acoes-cliente">
        <button
          type="button"
          className="botao-perigo"
          onClick={() => setAberto(true)}
        >
          Cancelar agendamento
        </button>
      </div>
    );
  }

  return (
    <form className="formulario-cartao" onSubmit={confirmar} noValidate>
      <h3>Cancelar agendamento #{agendamento.id}</h3>

      <fieldset disabled={salvando}>
        <div className="campo">
          <label htmlFor={idCampo}>Motivo do cancelamento *</label>

          <textarea
            id={idCampo}
            value={motivo}
            onChange={(evento) => {
              setMotivo(evento.target.value);
              setErro("");
            }}
            rows={3}
            maxLength={TAMANHO_MAXIMO_MOTIVO}
            required
            aria-invalid={erro ? "true" : "false"}
            aria-describedby={erro ? `${idCampo}-erro` : undefined}
          />

          <small>
            O cancelamento não pode ser desfeito. Para atender o cliente depois,
            crie um novo agendamento.
          </small>
        </div>

        <div className="acoes-formulario">
          <button type="submit" className="botao-perigo">
            {salvando ? "Cancelando..." : "Confirmar cancelamento"}
          </button>

          <button type="button" className="botao-secundario" onClick={fechar}>
            Voltar
          </button>
        </div>
      </fieldset>

      {erro && (
        <p id={`${idCampo}-erro`} className="erro-campo" role="alert">
          {erro}
        </p>
      )}
    </form>
  );
}

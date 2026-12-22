import { useState } from "react";
import { registrarEntrega } from "../services/ordemServicoService";
import { mensagemErro } from "../services/api";
import { ACEITAR_VIDEO, AJUDA_VIDEO, validarVideo } from "../utils/video";

export default function EntregaForm({ ordemServico, devolucao = false, onSalvo }) {
  const [entreguePor, setEntreguePor] = useState("");
  const [video, setVideo] = useState(null);
  const [salvando, setSalvando] = useState(false);
  const [erro, setErro] = useState("");

  async function enviarEntrega(evento) {
    evento.preventDefault();

    if (salvando) return;

    const responsavel = entreguePor.trim();

    if (!responsavel) {
      setErro(
        devolucao
          ? "Informe o funcionário responsável pela devolução."
          : "Informe o funcionário responsável pela entrega.",
      );
      return;
    }

    if (responsavel.length > 150) {
      setErro("O nome do responsável deve ter no máximo 150 caracteres.");
      return;
    }

    const erroVideo = validarVideo(video);

    if (erroVideo) {
      setErro(erroVideo);
      return;
    }

    setSalvando(true);
    setErro("");

    try {
      const salva = await registrarEntrega(ordemServico.id, responsavel, video);

      onSalvo(salva);
    } catch (error) {
      setErro(mensagemErro(error));
    } finally {
      setSalvando(false);
    }
  }

  return (
    <form className="formulario-cartao" onSubmit={enviarEntrega} noValidate>
      <h3>
        {devolucao ? "Registrar devolução do veículo" : "Registrar entrega do veículo"}
      </h3>

      {devolucao && (
        <p>
          O cliente reprovou o orçamento. O veículo é devolvido sem execução do
          serviço.
        </p>
      )}

      <fieldset disabled={salvando}>
        <div className="campo">
          <label htmlFor={`entregue-por-${ordemServico.id}`}>
            {devolucao
              ? "Funcionário responsável pela devolução *"
              : "Funcionário responsável pela entrega *"}
          </label>

          <input
            id={`entregue-por-${ordemServico.id}`}
            type="text"
            value={entreguePor}
            onChange={(evento) => {
              setEntreguePor(evento.target.value);
              setErro("");
            }}
            maxLength={150}
            required
          />
        </div>

        <div className="campo">
          <label htmlFor={`video-saida-${ordemServico.id}`}>
            Vídeo de vistoria de saída — opcional
          </label>

          <input
            id={`video-saida-${ordemServico.id}`}
            type="file"
            accept={ACEITAR_VIDEO}
            onChange={(evento) => {
              setVideo(evento.target.files?.[0] || null);
              setErro("");
            }}
          />

          <small className="ajuda-campo">{AJUDA_VIDEO}</small>
        </div>

        <button type="submit" className="botao-sucesso">
          {salvando
            ? devolucao
              ? "Registrando devolução..."
              : "Registrando entrega..."
            : devolucao
              ? "Confirmar devolução"
              : "Confirmar entrega"}
        </button>
      </fieldset>

      {erro && (
        <p className="erro-campo" role="alert">
          {erro}
        </p>
      )}
    </form>
  );
}

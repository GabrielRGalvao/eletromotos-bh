import { useEffect, useId, useRef } from "react";

/**
 * Janela de confirmação no padrão visual do sistema. Usa o elemento <dialog>
 * nativo: o foco fica preso na janela e a tecla Esc cancela.
 */
export default function DialogoConfirmacao({
  aberto,
  titulo,
  mensagem,
  textoConfirmar = "Confirmar",
  perigo = false,
  onConfirmar,
  onCancelar,
}) {
  const dialogo = useRef(null);
  const idTitulo = useId();
  const idMensagem = useId();

  useEffect(() => {
    const elemento = dialogo.current;
    if (!elemento) return;

    if (aberto && !elemento.open) {
      elemento.showModal();
    } else if (!aberto && elemento.open) {
      elemento.close();
    }
  }, [aberto]);

  return (
    <dialog
      ref={dialogo}
      className="dialogo-confirmacao"
      aria-labelledby={idTitulo}
      aria-describedby={idMensagem}
      onCancel={(evento) => {
        evento.preventDefault();
        onCancelar();
      }}
    >
      <h2 id={idTitulo}>{titulo}</h2>
      <p id={idMensagem}>{mensagem}</p>

      <div className="acoes-formulario">
        <button
          type="button"
          className={perigo ? "botao-perigo" : "botao-sucesso"}
          onClick={onConfirmar}
        >
          {textoConfirmar}
        </button>

        <button
          type="button"
          className="botao-secundario"
          onClick={onCancelar}
          autoFocus
        >
          Voltar
        </button>
      </div>
    </dialog>
  );
}

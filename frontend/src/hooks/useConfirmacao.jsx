import { useCallback, useState } from "react";
import DialogoConfirmacao from "../components/DialogoConfirmacao";

/**
 * Substitui window.confirm por uma janela no padrão do sistema:
 *
 *   const [confirmar, dialogo] = useConfirmacao();
 *   if (!(await confirmar({ titulo, mensagem, textoConfirmar, perigo }))) return;
 *   ...
 *   return <>{dialogo}...</>;
 */
export default function useConfirmacao() {
  const [pedido, setPedido] = useState(null);

  const confirmar = useCallback(
    (opcoes) =>
      new Promise((resolver) => {
        setPedido({ ...opcoes, resolver });
      }),
    [],
  );

  function responder(resposta) {
    pedido?.resolver(resposta);
    setPedido(null);
  }

  const dialogo = (
    <DialogoConfirmacao
      aberto={pedido !== null}
      titulo={pedido?.titulo ?? ""}
      mensagem={pedido?.mensagem ?? ""}
      textoConfirmar={pedido?.textoConfirmar}
      perigo={pedido?.perigo}
      onConfirmar={() => responder(true)}
      onCancelar={() => responder(false)}
    />
  );

  return [confirmar, dialogo];
}

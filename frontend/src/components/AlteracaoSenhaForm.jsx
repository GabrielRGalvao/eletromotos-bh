import { useId, useState } from "react";
import { alterarSenhaUsuario } from "../services/usuarioService";
import { mensagemErro } from "../services/api";
import { AJUDA_SENHA, SENHA_MAXIMO, validarSenha } from "../utils/senha";

/** Troca de senha de um usuário, com confirmação e senha sempre mascarada. */
export default function AlteracaoSenhaForm({
  usuario,
  propria,
  onConcluido,
  onCancelar,
}) {
  const [senha, setSenha] = useState("");
  const [confirmacao, setConfirmacao] = useState("");
  const [erros, setErros] = useState({});
  const [erro, setErro] = useState("");
  const [salvando, setSalvando] = useState(false);
  const id = useId();

  async function salvar(evento) {
    evento.preventDefault();

    if (salvando) return;

    const errosLocais = {};
    const erroSenha = validarSenha(senha);

    if (erroSenha) errosLocais.senha = erroSenha;
    if (!errosLocais.senha && confirmacao !== senha) {
      errosLocais.confirmacao = "As senhas não conferem";
    }

    setErros(errosLocais);
    setErro("");

    if (Object.keys(errosLocais).length > 0) return;

    setSalvando(true);

    try {
      await alterarSenhaUsuario(usuario.id, senha);
      onConcluido(
        propria
          ? "Sua senha foi alterada. Suas outras sessões abertas foram encerradas."
          : `Senha de ${usuario.nome} alterada. As sessões abertas desse usuário foram encerradas.`,
      );
    } catch (error) {
      setErro(mensagemErro(error));
      setErros(error.campos || {});
    } finally {
      setSalvando(false);
    }
  }

  return (
    <form className="formulario-cartao" onSubmit={salvar} noValidate>
      <h3>Alterar senha de {usuario.nome}</h3>

      <fieldset disabled={salvando}>
        <div className="campo">
          <label htmlFor={`${id}-senha`}>Nova senha *</label>
          <input
            id={`${id}-senha`}
            type="password"
            autoComplete="new-password"
            value={senha}
            onChange={(evento) => {
              setSenha(evento.target.value);
              setErros({});
              setErro("");
            }}
            maxLength={SENHA_MAXIMO}
            required
            aria-invalid={Boolean(erros.senha)}
            aria-describedby={`${id}-ajuda${erros.senha ? ` ${id}-erro-senha` : ""}`}
          />
          <span className="ajuda-campo" id={`${id}-ajuda`}>
            {AJUDA_SENHA}
          </span>
          {erros.senha && (
            <span className="erro-campo" id={`${id}-erro-senha`}>
              {erros.senha}
            </span>
          )}
        </div>

        <div className="campo">
          <label htmlFor={`${id}-confirmacao`}>Confirme a nova senha *</label>
          <input
            id={`${id}-confirmacao`}
            type="password"
            autoComplete="new-password"
            value={confirmacao}
            onChange={(evento) => {
              setConfirmacao(evento.target.value);
              setErros({});
              setErro("");
            }}
            maxLength={SENHA_MAXIMO}
            required
            aria-invalid={Boolean(erros.confirmacao)}
            aria-describedby={
              erros.confirmacao ? `${id}-erro-confirmacao` : undefined
            }
          />
          {erros.confirmacao && (
            <span className="erro-campo" id={`${id}-erro-confirmacao`}>
              {erros.confirmacao}
            </span>
          )}
        </div>

        <div className="acoes-formulario">
          <button type="submit">
            {salvando ? "Salvando senha..." : "Salvar nova senha"}
          </button>
          <button type="button" className="botao-secundario" onClick={onCancelar}>
            Cancelar
          </button>
        </div>
      </fieldset>

      {erro && (
        <p className="erro-campo" role="alert">
          {erro}
        </p>
      )}
    </form>
  );
}

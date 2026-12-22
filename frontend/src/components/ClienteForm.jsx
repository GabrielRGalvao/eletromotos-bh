import { useState } from "react";
import { cadastrarCliente, atualizarCliente } from "../services/clienteService";
import { mensagemErro } from "../services/api";

const campos = [
  {
    nome: "nome",
    rotulo: "Nome",
    tipo: "text",
    limite: 150,
    obrigatorio: true,
  },
  {
    nome: "telefone",
    rotulo: "Telefone",
    tipo: "tel",
    limite: 20,
    obrigatorio: true,
  },
  {
    nome: "email",
    rotulo: "Email",
    tipo: "email",
    limite: 254,
    obrigatorio: false,
  },
  {
    nome: "cpf",
    rotulo: "CPF",
    tipo: "text",
    limite: 14,
    obrigatorio: false,
  },
];

function formatarCpf(valor) {
  const numeros = valor.replace(/\D/g, "").slice(0, 11);

  return numeros
    .replace(/^(\d{3})(\d)/, "$1.$2")
    .replace(/^(\d{3})\.(\d{3})(\d)/, "$1.$2.$3")
    .replace(/\.(\d{3})(\d)/, ".$1-$2");
}

export default function ClienteForm({
  cliente,
  onSalvo,
  onCancelar,
  salvando,
  onSalvandoChange,
}) {
  const [erro, setErro] = useState("");
  const [errosCampos, setErrosCampos] = useState({});
  const editando = Boolean(cliente);

  async function enviar(evento) {
    evento.preventDefault();

    if (salvando) return;

    const formulario = evento.currentTarget;
    const dados = new FormData(formulario);

    const dadosCliente = {
      nome: dados.get("nome").trim(),
      telefone: dados.get("telefone").trim(),
      email: dados.get("email").trim() || null,
      cpf: dados.get("cpf").replace(/\D/g, "") || null,
      observacoes: dados.get("observacoes").trim() || null,
    };

    const errosLocais = {};

    if (!dadosCliente.nome) errosLocais.nome = "Informe o nome do cliente";
    if (!dadosCliente.telefone) errosLocais.telefone = "Informe o telefone";
    if (dadosCliente.cpf && dadosCliente.cpf.length !== 11) {
      errosLocais.cpf = "O CPF deve ter 11 dígitos";
    }

    if (Object.keys(errosLocais).length > 0) {
      setErrosCampos(errosLocais);
      setErro("Confira os campos destacados.");
      return;
    }

    onSalvandoChange(true);
    setErro("");
    setErrosCampos({});

    try {
      const clienteSalvo = editando
        ? await atualizarCliente(cliente.id, dadosCliente)
        : await cadastrarCliente(dadosCliente);

      if (!editando) {
        formulario.reset();
      }

      onSalvo(clienteSalvo);
    } catch (error) {
      setErro(mensagemErro(error));
      setErrosCampos(error.campos || {});
    } finally {
      onSalvandoChange(false);
    }
  }

  return (
    <section className="painel-formulario" aria-labelledby="titulo-cadastro">
      <h2 id="titulo-cadastro">
        {editando ? "Editar cliente" : "Novo cliente"}
      </h2>
      <p>Campos marcados com * são obrigatórios.</p>

      <form onSubmit={enviar} noValidate>
        <fieldset disabled={salvando}>
          <legend className="legenda-formulario">Dados do cliente</legend>

          <div className="grade-formulario">
            {campos.map((campo) => (
              <div className="campo" key={campo.nome}>
                <label htmlFor={`cliente-${campo.nome}`}>
                  {campo.rotulo}
                  {campo.obrigatorio ? " *" : " — opcional"}
                </label>

                <input
                  id={`cliente-${campo.nome}`}
                  name={campo.nome}
                  type={campo.tipo}
                  maxLength={campo.limite}
                  required={campo.obrigatorio}
                  defaultValue={
                    campo.nome === "cpf"
                      ? formatarCpf(cliente?.cpf ?? "")
                      : (cliente?.[campo.nome] ?? "")
                  }
                  inputMode={campo.nome === "cpf" ? "numeric" : undefined}
                  placeholder={
                    campo.nome === "cpf" ? "000.000.000-00" : undefined
                  }
                  onChange={
                    campo.nome === "cpf"
                      ? (evento) => {
                          evento.target.value = formatarCpf(
                            evento.target.value,
                          );
                        }
                      : undefined
                  }
                  aria-invalid={Boolean(errosCampos[campo.nome])}
                  aria-describedby={
                    errosCampos[campo.nome] ? `erro-${campo.nome}` : undefined
                  }
                />

                {errosCampos[campo.nome] && (
                  <span className="erro-campo" id={`erro-${campo.nome}`}>
                    {errosCampos[campo.nome]}
                  </span>
                )}
              </div>
            ))}
          </div>

          <div className="campo">
            <label htmlFor="cliente-observacoes">Observações — opcional</label>
            <textarea
              id="cliente-observacoes"
              name="observacoes"
              rows={3}
              defaultValue={cliente?.observacoes ?? ""}
            />
          </div>

          <div className="acoes-formulario">
            <button type="submit">
              {salvando
                ? "Salvando..."
                : editando
                  ? "Salvar alterações"
                  : "Salvar cliente"}
            </button>

            {editando && (
              <button
                type="button"
                className="botao-secundario"
                onClick={onCancelar}
              >
                Cancelar edição
              </button>
            )}
          </div>
        </fieldset>

        {erro && (
          <p className="erro-campo" role="alert">
            {erro}
          </p>
        )}
      </form>
    </section>
  );
}

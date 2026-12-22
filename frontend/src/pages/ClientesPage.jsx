import { useEffect, useState } from "react";
import ClienteForm from "../components/ClienteForm";
import { listarClientes, excluirCliente } from "../services/clienteService";
import VeiculosClientePage from "./VeiculosClientePage";
import useConfirmacao from "../hooks/useConfirmacao";
import { mensagemErro } from "../services/api";

function normalizarTexto(valor) {
  return String(valor ?? "")
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase()
    .trim();
}

function somenteNumeros(valor) {
  return String(valor ?? "").replace(/\D/g, "");
}

export default function ClientesPage() {
  const [clientes, setClientes] = useState([]);
  const [carregando, setCarregando] = useState(true);
  const [erro, setErro] = useState("");
  const [clienteEmEdicao, setClienteEmEdicao] = useState(null);
  const [salvando, setSalvando] = useState(false);
  const [sucesso, setSucesso] = useState("");
  const [excluindoId, setExcluindoId] = useState(null);
  const [erroExclusao, setErroExclusao] = useState("");
  const [clienteDosVeiculos, setClienteDosVeiculos] = useState(null);
  const [pesquisa, setPesquisa] = useState("");
  const [tentativa, setTentativa] = useState(0);
  const [confirmar, dialogoConfirmacao] = useConfirmacao();

  const ocupado = salvando || excluindoId !== null;
  const termoTexto = normalizarTexto(pesquisa);
  const termoNumerico = somenteNumeros(pesquisa);

  const clientesFiltrados = clientes.filter((cliente) => {
    if (!pesquisa.trim()) return true;

    const nomeCorresponde = normalizarTexto(cliente.nome).includes(termoTexto);
    const telefoneCorresponde =
      termoNumerico.length > 0 &&
      somenteNumeros(cliente.telefone).includes(termoNumerico);
    const cpfCorresponde =
      termoNumerico.length > 0 &&
      somenteNumeros(cliente.cpf).includes(termoNumerico);

    return nomeCorresponde || telefoneCorresponde || cpfCorresponde;
  });

  useEffect(() => {
    const controller = new AbortController();

    async function carregarClientes() {
      setCarregando(true);
      setErro("");

      try {
        const dados = await listarClientes(controller.signal);

        if (!controller.signal.aborted) {
          setClientes(dados);
        }
      } catch (error) {
        if (!controller.signal.aborted) {
          setErro(mensagemErro(error));
        }
      } finally {
        if (!controller.signal.aborted) {
          setCarregando(false);
        }
      }
    }

    carregarClientes();

    return () => controller.abort();
  }, [tentativa]);

  function salvarClienteNaLista(clienteSalvo) {
    setClientes((atuais) => {
      const jaExiste = atuais.some((cliente) => cliente.id === clienteSalvo.id);

      if (jaExiste) {
        return atuais.map((cliente) =>
          cliente.id === clienteSalvo.id ? clienteSalvo : cliente,
        );
      }

      return [...atuais, clienteSalvo];
    });

    setSucesso(
      clienteEmEdicao
        ? "Cliente atualizado com sucesso."
        : "Cliente cadastrado com sucesso.",
    );

    setClienteEmEdicao(null);
  }

  function iniciarEdicao(cliente) {
    setSucesso("");
    setErroExclusao("");
    setClienteEmEdicao(cliente);
    document.getElementById("titulo-cadastro")?.scrollIntoView({
      behavior: "smooth",
      block: "start",
    });
  }

  function cancelarEdicao() {
    setClienteEmEdicao(null);
    setSucesso("");
  }

  async function confirmarExclusao(cliente) {
    if (ocupado) return;

    const confirmou = await confirmar({
      titulo: "Excluir cliente",
      mensagem: `Excluir o cliente "${cliente.nome}"? Esta ação não pode ser desfeita.`,
      textoConfirmar: "Excluir cliente",
      perigo: true,
    });

    if (!confirmou) return;

    setExcluindoId(cliente.id);
    setErroExclusao("");
    setSucesso("");

    try {
      await excluirCliente(cliente.id);

      setClientes((atuais) => atuais.filter((item) => item.id !== cliente.id));

      if (clienteEmEdicao?.id === cliente.id) {
        setClienteEmEdicao(null);
      }

      setSucesso("Cliente excluído com sucesso.");
    } catch (error) {
      setErroExclusao(mensagemErro(error));
    } finally {
      setExcluindoId(null);
    }
  }

  if (clienteDosVeiculos) {
    return (
      <VeiculosClientePage
        key={clienteDosVeiculos.id}
        cliente={clienteDosVeiculos}
        onVoltar={() => setClienteDosVeiculos(null)}
      />
    );
  }

  return (
    <div className="pagina">
      <header className="cabecalho-pagina">
        <p className="etiqueta">CADASTROS</p>
        <h1>Clientes</h1>
        <p>Consulte os clientes da oficina e seus contatos.</p>
      </header>

      {carregando && (
        <p className="aviso" role="status">
          Carregando clientes...
        </p>
      )}

      {dialogoConfirmacao}

      {!carregando && erro && (
        <div className="aviso aviso-erro" role="alert">
          <p>{erro}</p>
          <button
            type="button"
            onClick={() => setTentativa((atual) => atual + 1)}
          >
            Tentar novamente
          </button>
        </div>
      )}

      {!carregando && !erro && (
        <>
          <ClienteForm
            key={clienteEmEdicao?.id ?? "novo"}
            cliente={clienteEmEdicao}
            onSalvo={salvarClienteNaLista}
            onCancelar={cancelarEdicao}
            salvando={ocupado}
            onSalvandoChange={setSalvando}
          />

          {sucesso && (
            <p className="mensagem-sucesso" role="status">
              {sucesso}
            </p>
          )}

          {erroExclusao && (
            <p className="erro-campo" role="alert">
              {erroExclusao}
            </p>
          )}

          <section className="campo" aria-label="Pesquisar clientes">
            <label htmlFor="pesquisa-clientes">Pesquisar clientes</label>
            <input
              id="pesquisa-clientes"
              type="search"
              value={pesquisa}
              onChange={(evento) => setPesquisa(evento.target.value)}
              placeholder="Digite nome, telefone ou CPF"
            />
          </section>

          <p className="resumo">
            {pesquisa.trim()
              ? `${clientesFiltrados.length} de ${clientes.length} cliente(s) encontrado(s)`
              : `${clientes.length} cliente(s) cadastrado(s)`}
          </p>

          {clientes.length === 0 ? (
            <p className="aviso">Nenhum cliente cadastrado ainda.</p>
          ) : clientesFiltrados.length === 0 ? (
            <p className="aviso">
              Nenhum cliente encontrado para essa pesquisa.
            </p>
          ) : (
            <ul className="lista-clientes">
              {clientesFiltrados.map((cliente) => (
                <li className="cartao-cliente" key={cliente.id}>
                  <h2>{cliente.nome}</h2>
                  <dl>
                    <dt>Telefone</dt>
                    <dd>{cliente.telefone}</dd>

                    <dt>Email</dt>
                    <dd>{cliente.email || "Não informado"}</dd>

                    {cliente.observacoes && (
                      <>
                        <dt>Observações</dt>
                        <dd className="observacoes-cliente">
                          {cliente.observacoes}
                        </dd>
                      </>
                    )}
                  </dl>
                  <div className="acoes-formulario acoes-cliente">
                    <button
                      type="button"
                      className="botao-secundario"
                      disabled={ocupado || clienteEmEdicao !== null}
                      onClick={() => setClienteDosVeiculos(cliente)}
                      aria-label={`Ver veículos de ${cliente.nome}`}
                    >
                      Veículos
                    </button>

                    <button
                      type="button"
                      className="botao-secundario"
                      disabled={ocupado}
                      onClick={() => iniciarEdicao(cliente)}
                      aria-label={`Editar ${cliente.nome}`}
                    >
                      Editar
                    </button>

                    <button
                      type="button"
                      className="botao-perigo"
                      disabled={ocupado}
                      onClick={() => confirmarExclusao(cliente)}
                      aria-label={`Excluir ${cliente.nome}`}
                    >
                      {excluindoId === cliente.id ? "Excluindo..." : "Excluir"}
                    </button>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </>
      )}
    </div>
  );
}

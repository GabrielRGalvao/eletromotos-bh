import { useEffect, useRef, useState } from "react";
import {
  alterarSenhaUsuario,
  alterarStatusUsuario,
  atualizarUsuario,
  cadastrarUsuario,
  listarMecanicosParaUsuarios,
  listarUsuarios,
} from "../services/usuarioService";

const perfis = [
  { valor: "ADMINISTRADOR", texto: "Administrador" },
  { valor: "ATENDIMENTO", texto: "Atendimento" },
  { valor: "MECANICO", texto: "Mecânico" },
];

function mensagemErro(erro) {
  return erro instanceof TypeError
    ? "Não foi possível conectar. Confira se o backend está funcionando."
    : erro.message;
}

function nomePerfil(perfil) {
  return perfis.find((item) => item.valor === perfil)?.texto || perfil;
}

function formatarData(data) {
  if (!data) return "Não informado";

  return new Intl.DateTimeFormat("pt-BR", {
    dateStyle: "short",
    timeStyle: "short",
  }).format(new Date(data));
}

export default function UsuariosPage() {
  const [usuarios, setUsuarios] = useState([]);
  const [mecanicos, setMecanicos] = useState([]);
  const [carregando, setCarregando] = useState(true);
  const [erroLista, setErroLista] = useState("");
  const [tentativa, setTentativa] = useState(0);

  const [editandoId, setEditandoId] = useState(null);
  const [nome, setNome] = useState("");
  const [email, setEmail] = useState("");
  const [senha, setSenha] = useState("");
  const [perfil, setPerfil] = useState("ATENDIMENTO");
  const [mecanicoId, setMecanicoId] = useState("");

  const [salvando, setSalvando] = useState(false);
  const [alterandoId, setAlterandoId] = useState(null);
  const [erro, setErro] = useState("");
  const [sucesso, setSucesso] = useState("");

  const campoNome = useRef(null);
  const ocupado = salvando || alterandoId !== null;

  useEffect(() => {
    const controller = new AbortController();

    async function carregar() {
      setCarregando(true);
      setErroLista("");

      try {
        const [listaUsuarios, listaMecanicos] = await Promise.all([
          listarUsuarios(controller.signal),
          listarMecanicosParaUsuarios(controller.signal),
        ]);

        if (!controller.signal.aborted) {
          setUsuarios(listaUsuarios);
          setMecanicos(listaMecanicos);
        }
      } catch (error) {
        if (!controller.signal.aborted) {
          setErroLista(mensagemErro(error));
        }
      } finally {
        if (!controller.signal.aborted) {
          setCarregando(false);
        }
      }
    }

    carregar();

    return () => controller.abort();
  }, [tentativa]);

  function limparMensagens() {
    setErro("");
    setSucesso("");
  }

  function limparFormulario() {
    setEditandoId(null);
    setNome("");
    setEmail("");
    setSenha("");
    setPerfil("ATENDIMENTO");
    setMecanicoId("");
    limparMensagens();
  }

  function iniciarEdicao(usuario) {
    limparMensagens();
    setEditandoId(usuario.id);
    setNome(usuario.nome);
    setEmail(usuario.email);
    setSenha("");
    setPerfil(usuario.perfil);
    setMecanicoId(usuario.mecanicoId ? String(usuario.mecanicoId) : "");
    campoNome.current?.focus();
  }

  function atualizarLista(usuarioSalvo) {
    setUsuarios((atuais) => {
      const existe = atuais.some((item) => item.id === usuarioSalvo.id);

      return existe
        ? atuais.map((item) =>
            item.id === usuarioSalvo.id ? usuarioSalvo : item,
          )
        : [...atuais, usuarioSalvo];
    });
  }

  async function salvar(evento) {
    evento.preventDefault();

    if (ocupado) return;

    setSalvando(true);
    limparMensagens();

    const dados = {
      nome: nome.trim(),
      email: email.trim(),
      perfil,
      mecanicoId: perfil === "MECANICO" ? Number(mecanicoId) : null,
    };

    try {
      let salvo;

      if (editandoId === null) {
        salvo = await cadastrarUsuario({
          ...dados,
          senha,
        });
      } else {
        salvo = await atualizarUsuario(editandoId, dados);
      }

      const mensagem =
        editandoId === null
          ? "Usuário cadastrado com sucesso."
          : "Usuário atualizado com sucesso.";

      atualizarLista(salvo);
      limparFormulario();
      setSucesso(mensagem);
    } catch (error) {
      setErro(mensagemErro(error));
    } finally {
      setSalvando(false);
    }
  }

  async function alterarSenha(usuario) {
    const novaSenha = window.prompt(
      `Informe a nova senha para ${usuario.nome}. Mínimo de 8 caracteres.`,
    );

    if (novaSenha === null) return;

    if (novaSenha.length < 8 || novaSenha.length > 72) {
      setErro("A senha deve possuir entre 8 e 72 caracteres.");
      setSucesso("");
      return;
    }

    setAlterandoId(usuario.id);
    limparMensagens();

    try {
      await alterarSenhaUsuario(usuario.id, novaSenha);
      setSucesso(`Senha de ${usuario.nome} alterada com sucesso.`);
    } catch (error) {
      setErro(mensagemErro(error));
    } finally {
      setAlterandoId(null);
    }
  }

  async function alternarStatus(usuario) {
    if (ocupado) return;

    const acao = usuario.ativo ? "Inativar" : "Ativar";

    if (!window.confirm(`${acao} o usuário "${usuario.nome}"?`)) {
      return;
    }

    setAlterandoId(usuario.id);
    limparMensagens();

    try {
      const salvo = await alterarStatusUsuario(usuario.id, !usuario.ativo);

      atualizarLista(salvo);

      setSucesso(
        salvo.ativo
          ? "Usuário ativado com sucesso."
          : "Usuário inativado com sucesso.",
      );

      if (editandoId === usuario.id) {
        limparFormulario();
      }
    } catch (error) {
      setErro(mensagemErro(error));
    } finally {
      setAlterandoId(null);
    }
  }

  const usuariosOrdenados = [...usuarios].sort(
    (a, b) => a.nome.localeCompare(b.nome, "pt-BR") || a.id - b.id,
  );

  return (
    <main className="pagina">
      <header className="cabecalho-pagina">
        <p className="etiqueta">ADMINISTRAÇÃO</p>
        <h1>Usuários</h1>
        <p>Gerencie os acessos e as permissões dos funcionários.</p>
      </header>

      {carregando && (
        <p className="aviso" role="status">
          Carregando usuários...
        </p>
      )}

      {!carregando && erroLista && (
        <div className="aviso aviso-erro" role="alert">
          <p>{erroLista}</p>
          <button
            type="button"
            onClick={() => setTentativa((atual) => atual + 1)}
          >
            Tentar novamente
          </button>
        </div>
      )}

      {!carregando && !erroLista && (
        <>
          <section
            className="painel-formulario"
            aria-labelledby="titulo-usuario"
          >
            <h2 id="titulo-usuario">
              {editandoId !== null ? "Editar usuário" : "Novo usuário"}
            </h2>

            <form onSubmit={salvar} noValidate>
              <fieldset disabled={ocupado}>
                <legend className="legenda-formulario">Dados de acesso</legend>

                <div className="campo">
                  <label htmlFor="usuario-nome">Nome — obrigatório</label>
                  <input
                    ref={campoNome}
                    id="usuario-nome"
                    type="text"
                    value={nome}
                    onChange={(evento) => {
                      setNome(evento.target.value);
                      limparMensagens();
                    }}
                    maxLength={150}
                    required
                  />
                </div>

                <div className="campo">
                  <label htmlFor="usuario-email">E-mail — obrigatório</label>
                  <input
                    id="usuario-email"
                    type="email"
                    value={email}
                    onChange={(evento) => {
                      setEmail(evento.target.value);
                      limparMensagens();
                    }}
                    maxLength={255}
                    required
                  />
                </div>

                {editandoId === null && (
                  <div className="campo">
                    <label htmlFor="usuario-senha">
                      Senha — mínimo de 8 caracteres
                    </label>
                    <input
                      id="usuario-senha"
                      type="password"
                      value={senha}
                      onChange={(evento) => {
                        setSenha(evento.target.value);
                        limparMensagens();
                      }}
                      minLength={8}
                      maxLength={72}
                      autoComplete="new-password"
                      required
                    />
                  </div>
                )}

                <div className="campo">
                  <label htmlFor="usuario-perfil">Perfil de acesso</label>
                  <select
                    id="usuario-perfil"
                    value={perfil}
                    onChange={(evento) => {
                      setPerfil(evento.target.value);
                      setMecanicoId("");
                      limparMensagens();
                    }}
                    required
                  >
                    {perfis.map((item) => (
                      <option key={item.valor} value={item.valor}>
                        {item.texto}
                      </option>
                    ))}
                  </select>
                </div>

                {perfil === "MECANICO" && (
                  <div className="campo">
                    <label htmlFor="usuario-mecanico">Mecânico associado</label>
                    <select
                      id="usuario-mecanico"
                      value={mecanicoId}
                      onChange={(evento) => {
                        setMecanicoId(evento.target.value);
                        limparMensagens();
                      }}
                      required
                    >
                      <option value="">Selecione um mecânico</option>
                      {mecanicos.map((mecanico) => (
                        <option key={mecanico.id} value={mecanico.id}>
                          {mecanico.nome}
                        </option>
                      ))}
                    </select>
                  </div>
                )}

                <div className="acoes-formulario">
                  <button type="submit">
                    {salvando
                      ? "Salvando..."
                      : editandoId !== null
                        ? "Salvar alterações"
                        : "Cadastrar usuário"}
                  </button>

                  {editandoId !== null && (
                    <button
                      type="button"
                      className="botao-secundario"
                      onClick={limparFormulario}
                    >
                      Cancelar edição
                    </button>
                  )}
                </div>
              </fieldset>
            </form>
          </section>

          {erro && (
            <p className="erro-campo" role="alert">
              {erro}
            </p>
          )}

          {sucesso && (
            <p className="mensagem-sucesso" role="status">
              {sucesso}
            </p>
          )}

          <p className="resumo">{usuarios.length} usuário(s) cadastrado(s)</p>

          {usuarios.length === 0 ? (
            <p className="aviso">Nenhum usuário cadastrado.</p>
          ) : (
            <ul className="lista-clientes">
              {usuariosOrdenados.map((usuario) => (
                <li className="cartao-cliente" key={usuario.id}>
                  <h2>{usuario.nome}</h2>
                  <p>{usuario.email}</p>
                  <p>Perfil: {nomePerfil(usuario.perfil)}</p>

                  {usuario.mecanicoNome && (
                    <p>Mecânico associado: {usuario.mecanicoNome}</p>
                  )}

                  <p>Cadastrado em: {formatarData(usuario.dataCadastro)}</p>

                  <span
                    className={
                      usuario.ativo
                        ? "situacao-mecanico situacao-ativa"
                        : "situacao-mecanico situacao-inativa"
                    }
                  >
                    {usuario.ativo ? "Ativo" : "Inativo"}
                  </span>

                  <div className="acoes-formulario acoes-cliente">
                    <button
                      type="button"
                      className="botao-secundario"
                      disabled={ocupado}
                      onClick={() => iniciarEdicao(usuario)}
                    >
                      Editar
                    </button>

                    <button
                      type="button"
                      className="botao-secundario"
                      disabled={ocupado || !usuario.ativo}
                      onClick={() => alterarSenha(usuario)}
                    >
                      Alterar senha
                    </button>

                    <button
                      type="button"
                      className={
                        usuario.ativo ? "botao-perigo" : "botao-secundario"
                      }
                      disabled={ocupado}
                      onClick={() => alternarStatus(usuario)}
                    >
                      {alterandoId === usuario.id
                        ? "Atualizando..."
                        : usuario.ativo
                          ? "Inativar"
                          : "Ativar"}
                    </button>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </>
      )}
    </main>
  );
}

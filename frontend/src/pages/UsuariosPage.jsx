import { useEffect, useRef, useState } from "react";
import {
  alterarStatusUsuario,
  atualizarUsuario,
  cadastrarUsuario,
  listarUsuarios,
} from "../services/usuarioService";
import { listarMecanicosAtivos } from "../services/mecanicoService";
import { mensagemErro } from "../services/api";
import AlteracaoSenhaForm from "../components/AlteracaoSenhaForm";
import useConfirmacao from "../hooks/useConfirmacao";
import { formatarDataHora } from "../utils/formatacao";
import { AJUDA_SENHA, SENHA_MAXIMO, validarSenha } from "../utils/senha";

const perfis = [
  { valor: "ADMINISTRADOR", texto: "Administrador" },
  { valor: "ATENDIMENTO", texto: "Atendimento" },
  { valor: "MECANICO", texto: "Mecânico" },
];

function nomePerfil(perfil) {
  return perfis.find((item) => item.valor === perfil)?.texto || perfil;
}

function ErroCampo({ id, mensagem }) {
  return mensagem ? (
    <span className="erro-campo" id={id}>
      {mensagem}
    </span>
  ) : null;
}

export default function UsuariosPage({ usuarioLogado, onSessaoAlterada }) {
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
  const [errosCampos, setErrosCampos] = useState({});
  const [sucesso, setSucesso] = useState("");
  const [senhaDoUsuarioId, setSenhaDoUsuarioId] = useState(null);

  const campoNome = useRef(null);
  const [confirmar, dialogoConfirmacao] = useConfirmacao();
  const ocupado = salvando || alterandoId !== null;

  useEffect(() => {
    const controller = new AbortController();

    async function carregar() {
      setCarregando(true);
      setErroLista("");

      try {
        const [listaUsuarios, listaMecanicos] = await Promise.all([
          listarUsuarios(controller.signal),
          listarMecanicosAtivos(controller.signal),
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
    setErrosCampos({});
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
    setSenhaDoUsuarioId(null);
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

    limparMensagens();

    const dados = {
      nome: nome.trim(),
      email: email.trim(),
      perfil,
      mecanicoId: perfil === "MECANICO" ? Number(mecanicoId) : null,
    };

    const errosLocais = {};

    if (!dados.nome) errosLocais.nome = "Informe o nome";
    if (!dados.email) errosLocais.email = "Informe o e-mail";
    if (editandoId === null) {
      const erroSenha = validarSenha(senha);
      if (erroSenha) errosLocais.senha = erroSenha;
    }
    if (perfil === "MECANICO" && !mecanicoId) {
      errosLocais.mecanicoId = "Selecione o mecânico associado";
    }

    if (Object.keys(errosLocais).length > 0) {
      setErrosCampos(errosLocais);
      setErro("Confira os campos destacados.");
      return;
    }

    const alterandoProprioUsuario = editandoId === usuarioLogado?.id;

    setSalvando(true);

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

      // O próprio nome ou perfil mudou: atualiza o cabeçalho e o menu.
      if (alterandoProprioUsuario) {
        onSessaoAlterada?.();
      }
    } catch (error) {
      setErro(mensagemErro(error));
      setErrosCampos(error.campos || {});
    } finally {
      setSalvando(false);
    }
  }

  function abrirAlteracaoSenha(usuario) {
    limparMensagens();
    setSenhaDoUsuarioId(usuario.id);
  }

  function concluirAlteracaoSenha(mensagem) {
    setSenhaDoUsuarioId(null);
    setSucesso(mensagem);
  }

  async function alternarStatus(usuario) {
    if (ocupado) return;

    const confirmou = await confirmar(
      usuario.ativo
        ? {
            titulo: "Inativar usuário",
            mensagem: `Inativar "${usuario.nome}"? O acesso ao sistema é bloqueado e as sessões abertas são encerradas. O histórico registrado por esse usuário é mantido.`,
            textoConfirmar: "Inativar",
            perigo: true,
          }
        : {
            titulo: "Ativar usuário",
            mensagem: `Ativar "${usuario.nome}"? O acesso ao sistema volta a ser permitido.`,
            textoConfirmar: "Ativar",
          },
    );

    if (!confirmou) return;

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

  // Na edição, o mecânico já associado aparece mesmo que esteja inativo.
  const usuarioEditado = usuarios.find((item) => item.id === editandoId);
  const opcoesMecanico =
    usuarioEditado?.mecanicoId &&
    !mecanicos.some((item) => item.id === usuarioEditado.mecanicoId)
      ? [
          ...mecanicos,
          {
            id: usuarioEditado.mecanicoId,
            nome: usuarioEditado.mecanicoNome,
            ativo: false,
          },
        ]
      : mecanicos;

  const usuariosOrdenados = [...usuarios].sort(
    (a, b) => a.nome.localeCompare(b.nome, "pt-BR") || a.id - b.id,
  );

  return (
    <div className="pagina">
      <header className="cabecalho-pagina">
        <p className="etiqueta">ADMINISTRAÇÃO</p>
        <h1>Usuários</h1>
        <p>Gerencie os acessos e as permissões dos funcionários.</p>
      </header>

      {dialogoConfirmacao}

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
                  <label htmlFor="usuario-nome">Nome *</label>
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
                    aria-invalid={Boolean(errosCampos.nome)}
                    aria-describedby={
                      errosCampos.nome ? "erro-usuario-nome" : undefined
                    }
                  />
                  <ErroCampo id="erro-usuario-nome" mensagem={errosCampos.nome} />
                </div>

                <div className="campo">
                  <label htmlFor="usuario-email">E-mail *</label>
                  <input
                    id="usuario-email"
                    type="email"
                    value={email}
                    onChange={(evento) => {
                      setEmail(evento.target.value);
                      limparMensagens();
                    }}
                    maxLength={255}
                    autoComplete="off"
                    required
                    aria-invalid={Boolean(errosCampos.email)}
                    aria-describedby={
                      errosCampos.email ? "erro-usuario-email" : undefined
                    }
                  />
                  <ErroCampo
                    id="erro-usuario-email"
                    mensagem={errosCampos.email}
                  />
                </div>

                {editandoId === null && (
                  <div className="campo">
                    <label htmlFor="usuario-senha">Senha *</label>
                    <input
                      id="usuario-senha"
                      type="password"
                      value={senha}
                      onChange={(evento) => {
                        setSenha(evento.target.value);
                        limparMensagens();
                      }}
                      maxLength={SENHA_MAXIMO}
                      autoComplete="new-password"
                      required
                      aria-invalid={Boolean(errosCampos.senha)}
                      aria-describedby={`ajuda-usuario-senha${errosCampos.senha ? " erro-usuario-senha" : ""}`}
                    />
                    <span className="ajuda-campo" id="ajuda-usuario-senha">
                      {AJUDA_SENHA}
                    </span>
                    <ErroCampo
                      id="erro-usuario-senha"
                      mensagem={errosCampos.senha}
                    />
                  </div>
                )}

                <div className="campo">
                  <label htmlFor="usuario-perfil">Perfil de acesso *</label>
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
                    <label htmlFor="usuario-mecanico">Mecânico associado *</label>
                    <select
                      id="usuario-mecanico"
                      value={mecanicoId}
                      onChange={(evento) => {
                        setMecanicoId(evento.target.value);
                        limparMensagens();
                      }}
                      required
                      aria-invalid={Boolean(errosCampos.mecanicoId)}
                      aria-describedby={
                        errosCampos.mecanicoId
                          ? "erro-usuario-mecanico"
                          : undefined
                      }
                    >
                      <option value="">Selecione um mecânico</option>
                      {opcoesMecanico.map((mecanico) => (
                        <option key={mecanico.id} value={mecanico.id}>
                          {mecanico.nome}
                          {mecanico.ativo === false ? " (inativo)" : ""}
                        </option>
                      ))}
                    </select>
                    <ErroCampo
                      id="erro-usuario-mecanico"
                      mensagem={errosCampos.mecanicoId}
                    />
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
                  <h2>
                    {usuario.nome}
                    {usuario.id === usuarioLogado?.id && " (você)"}
                  </h2>
                  <p>{usuario.email}</p>
                  <p>Perfil: {nomePerfil(usuario.perfil)}</p>

                  {usuario.mecanicoNome && (
                    <p>Mecânico associado: {usuario.mecanicoNome}</p>
                  )}

                  <p>Cadastrado em: {formatarDataHora(usuario.dataCadastro)}</p>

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
                      disabled={
                        ocupado || !usuario.ativo || senhaDoUsuarioId !== null
                      }
                      onClick={() => abrirAlteracaoSenha(usuario)}
                    >
                      Alterar senha
                    </button>

                    <button
                      type="button"
                      className={
                        usuario.ativo ? "botao-perigo" : "botao-secundario"
                      }
                      disabled={
                        ocupado ||
                        (usuario.ativo && usuario.id === usuarioLogado?.id)
                      }
                      title={
                        usuario.ativo && usuario.id === usuarioLogado?.id
                          ? "Você não pode inativar o próprio acesso."
                          : undefined
                      }
                      onClick={() => alternarStatus(usuario)}
                    >
                      {alterandoId === usuario.id
                        ? "Atualizando..."
                        : usuario.ativo
                          ? "Inativar"
                          : "Ativar"}
                    </button>
                  </div>

                  {senhaDoUsuarioId === usuario.id && (
                    <AlteracaoSenhaForm
                      usuario={usuario}
                      propria={usuario.id === usuarioLogado?.id}
                      onConcluido={concluirAlteracaoSenha}
                      onCancelar={() => setSenhaDoUsuarioId(null)}
                    />
                  )}
                </li>
              ))}
            </ul>
          )}
        </>
      )}
    </div>
  );
}

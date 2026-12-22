import { useEffect, useState } from "react";
import ClientesPage from "./pages/ClientesPage";
import MecanicosPage from "./pages/MecanicosPage";
import AgendamentosPage from "./pages/AgendamentosPage";
import OrdensServicoPage from "./pages/OrdensServicoPage";
import UsuariosPage from "./pages/UsuariosPage";
import LoginPage from "./pages/LoginPage";
import { obterSessao, sair } from "./services/authService";
import { aoEncerrarSessao, ErroApi, mensagemErro } from "./services/api";

const PAGINA_INICIAL = "clientes";

const nomesPerfil = {
  ADMINISTRADOR: "Administrador",
  ATENDIMENTO: "Atendimento",
  MECANICO: "Mecânico",
};

const paginas = [
  {
    id: "clientes",
    titulo: "Clientes",
    descricao: "Cadastro e gerenciamento de clientes",
    icone: "♙",
  },
  {
    id: "mecanicos",
    titulo: "Mecânicos",
    descricao: "Gerenciamento da equipe técnica",
    icone: "⚙",
  },
  {
    id: "agendamentos",
    titulo: "Agendamentos",
    descricao: "Controle de agendamentos da oficina",
    icone: "▦",
  },
  {
    id: "ordens-servico",
    titulo: "Ordens de serviço",
    descricao: "Acompanhamento dos serviços da oficina",
    icone: "▤",
  },
  {
    id: "usuarios",
    titulo: "Usuários",
    descricao: "Gerenciamento de acessos e permissões",
    icone: "♙",
    somenteAdministrador: true,
  },
];

export default function App() {
  const [pagina, setPagina] = useState(PAGINA_INICIAL);
  const [usuario, setUsuario] = useState(undefined);
  const [menuAberto, setMenuAberto] = useState(false);
  const [saindo, setSaindo] = useState(false);
  const [erroSaida, setErroSaida] = useState("");
  // Aviso exibido na tela de login (sessão encerrada, falha de conexão).
  const [avisoLogin, setAvisoLogin] = useState("");

  useEffect(() => {
    obterSessao()
      .then(setUsuario)
      .catch((erro) => {
        setAvisoLogin(mensagemErro(erro));
        setUsuario(null);
      });
  }, []);

  // Qualquer 401 fora do login leva de volta à tela de login, uma única vez.
  useEffect(
    () =>
      aoEncerrarSessao(() => {
        setUsuario(null);
        setPagina(PAGINA_INICIAL);
        setMenuAberto(false);
        setErroSaida("");
        setAvisoLogin(
          "Sua sessão foi encerrada. Entre novamente para continuar.",
        );
      }),
    [],
  );

  function aoEntrar(usuarioAutenticado) {
    setAvisoLogin("");
    setPagina(PAGINA_INICIAL);
    setUsuario(usuarioAutenticado);
  }

  // Recarrega os dados do usuário logado (ex.: o próprio perfil foi alterado).
  async function atualizarSessao() {
    try {
      const atual = await obterSessao();

      if (atual) {
        setUsuario(atual);
      }
    } catch {
      // A próxima requisição trata eventual falha de sessão ou de conexão.
    }
  }

  async function encerrarSessao() {
    if (saindo) return;

    setSaindo(true);
    setErroSaida("");

    try {
      await sair();
      setAvisoLogin("");
      setPagina(PAGINA_INICIAL);
      setUsuario(null);
    } catch (erro) {
      if (erro instanceof ErroApi && erro.status === 401) {
        // A sessão já havia terminado; o aviso global leva ao login.
        return;
      }

      setErroSaida(`Não foi possível sair. ${mensagemErro(erro)}`);
    } finally {
      setSaindo(false);
    }
  }

  function navegar(destino) {
    setPagina(destino);
    setMenuAberto(false);
  }

  const paginasVisiveis = paginas.filter(
    (item) => !item.somenteAdministrador || usuario?.perfil === "ADMINISTRADOR",
  );

  // Página fora do perfil (ex.: após troca de perfil) volta para a inicial.
  const paginaAtual =
    paginasVisiveis.find((item) => item.id === pagina) ?? paginasVisiveis[0];
  const ehAdministrador = usuario?.perfil === "ADMINISTRADOR";

  if (usuario === undefined) {
    return (
      <main className="tela-carregamento">
        <div className="carregamento-conteudo">
          <span className="carregamento-icone">⚡</span>
          <p>Carregando EletroMotos BH...</p>
        </div>
      </main>
    );
  }

  if (usuario === null) {
    return <LoginPage aoEntrar={aoEntrar} aviso={avisoLogin} />;
  }

  return (
    <div className="estrutura-sistema">
      {menuAberto && (
        <button
          type="button"
          className="fundo-menu-mobile"
          aria-label="Fechar menu"
          onClick={() => setMenuAberto(false)}
        />
      )}

      <aside
        className={`menu-lateral ${menuAberto ? "menu-lateral-aberto" : ""}`}
      >
        <div className="marca-sistema">
          <div className="marca-icone">⚡</div>

          <div className="marca-textos">
            <strong>EletroMotos BH</strong>
            <span>GESTÃO DA OFICINA</span>
          </div>
        </div>

        <div className="menu-separador" />

        <nav className="menu-navegacao" aria-label="Menu principal">
          <span className="menu-legenda">MENU PRINCIPAL</span>

          {paginasVisiveis.map((item) => (
            <button
              key={item.id}
              type="button"
              className={`item-navegacao ${
                paginaAtual.id === item.id ? "item-navegacao-ativo" : ""
              }`}
              aria-current={paginaAtual.id === item.id ? "page" : undefined}
              onClick={() => navegar(item.id)}
            >
              <span className="item-navegacao-icone" aria-hidden="true">
                {item.icone}
              </span>

              <span>{item.titulo}</span>
            </button>
          ))}
        </nav>

        <div className="menu-rodape">
          <div className="indicador-sistema">
            <span className="indicador-online" />
            <span>Sistema operacional</span>
          </div>

          <span className="versao-sistema">EletroMotos BH</span>
        </div>
      </aside>

      <div className="area-principal">
        <header className="cabecalho-sistema">
          <div className="cabecalho-esquerda">
            <button
              type="button"
              className="botao-menu-mobile"
              aria-label="Abrir menu"
              aria-expanded={menuAberto}
              onClick={() => setMenuAberto(true)}
            >
              ☰
            </button>

            <div className="titulo-cabecalho">
              <span className="caminho-sistema">ELETROMOTOS BH / SISTEMA</span>
              <h1>{paginaAtual?.titulo}</h1>
            </div>
          </div>

          <div className="usuario-cabecalho">
            <div className="usuario-identificacao">
              <div className="usuario-avatar" aria-hidden="true">
                {usuario.nome?.trim()?.charAt(0)?.toUpperCase() || "U"}
              </div>

              <div className="usuario-dados">
                <strong>{usuario.nome}</strong>
                <span>{nomesPerfil[usuario.perfil] || usuario.perfil}</span>
              </div>
            </div>

            <button
              type="button"
              className="botao-sair"
              onClick={encerrarSessao}
              disabled={saindo}
            >
              {saindo ? "Saindo..." : "Sair"}
            </button>
          </div>
        </header>

        {erroSaida && (
          <div className="aviso aviso-erro aviso-sistema" role="alert">
            <p>{erroSaida}</p>
          </div>
        )}

        <main className="conteudo-principal">
          <div className="introducao-pagina">
            <div>
              <span className="etiqueta-pagina">GESTÃO DA OFICINA</span>
              <p>{paginaAtual?.descricao}</p>
            </div>
          </div>

          <div className="conteudo-paginas">
            {paginaAtual.id === "clientes" && <ClientesPage />}

            {paginaAtual.id === "mecanicos" && (
              <MecanicosPage podeGerenciar={ehAdministrador} />
            )}

            {paginaAtual.id === "agendamentos" && <AgendamentosPage />}

            {paginaAtual.id === "ordens-servico" && <OrdensServicoPage />}

            {paginaAtual.id === "usuarios" && ehAdministrador && (
              <UsuariosPage
                usuarioLogado={usuario}
                onSessaoAlterada={atualizarSessao}
              />
            )}
          </div>
        </main>
      </div>
    </div>
  );
}

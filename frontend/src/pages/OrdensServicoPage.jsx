import { useEffect, useState } from "react";
import DecisaoOrcamentoForm from "../components/DecisaoOrcamentoForm";
import DiagnosticoOrcamentoForm from "../components/DiagnosticoOrcamentoForm";
import RecebimentoForm from "../components/RecebimentoForm";
import ExecucaoConclusaoForm from "../components/ExecucaoConclusaoForm";
import EntregaForm from "../components/EntregaForm";
import { listarAgendamentos } from "../services/agendamentoService";
import { listarOrdensServico } from "../services/ordemServicoService";
import { mensagemErro } from "../services/api";
import { formatarDataHora } from "../utils/formatacao";

const situacoes = {
  EM_DIAGNOSTICO: "Em diagnóstico",
  AGUARDANDO_APROVACAO: "Aguardando aprovação",
  APROVADO: "Aprovado",
  AGUARDANDO_DEVOLUCAO: "Aguardando devolução",
  EM_EXECUCAO: "Em execução",
  CONCLUIDO: "Concluído",
  ENTREGUE: "Entregue",
};

// Filtro padrão mostra o que ainda exige ação da oficina.
const filtros = [
  { valor: "EM_ANDAMENTO", texto: "Em andamento (não entregues)" },
  { valor: "TODAS", texto: "Todas" },
  ...Object.entries(situacoes).map(([valor, texto]) => ({ valor, texto })),
];

function normalizarTexto(valor) {
  return String(valor ?? "")
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase()
    .trim();
}

function correspondeFiltro(ordem, filtro) {
  if (filtro === "TODAS") return true;
  if (filtro === "EM_ANDAMENTO") return ordem.status !== "ENTREGUE";
  return ordem.status === filtro;
}

function correspondeBusca(ordem, termo) {
  if (!termo) return true;

  const numero = termo.replace(/^#?0*/, "");

  return (
    normalizarTexto(ordem.clienteNome).includes(termo) ||
    normalizarTexto(`${ordem.veiculoMarca} ${ordem.veiculoModelo}`).includes(
      termo,
    ) ||
    (numero !== "" && String(ordem.id) === numero)
  );
}

const classesSituacao = {
  EM_DIAGNOSTICO: "situacao-em-diagnostico",
  AGUARDANDO_APROVACAO: "situacao-aguardando-aprovacao",
  APROVADO: "situacao-aprovado",
  AGUARDANDO_DEVOLUCAO: "situacao-aguardando-devolucao",
  EM_EXECUCAO: "situacao-em-execucao",
  CONCLUIDO: "situacao-concluido",
  ENTREGUE: "situacao-entregue",
};

// Data/hora da etapa e o usuário que a registrou. Ordens anteriores ao controle
// de autoria não têm autor, e isso é mostrado em vez de um nome inventado.
function formatarRegistro(dataHora, autor) {
  const quando = formatarDataHora(dataHora);

  return autor
    ? `${quando} — por ${autor}`
    : `${quando} — autor não registrado`;
}

function formatarVideo(tamanho, autor) {
  const descricao = formatarTamanho(tamanho);

  return autor ? `${descricao} — enviado por ${autor}` : descricao;
}

function formatarTamanho(tamanho) {
  if (tamanho == null) return "Não informado";

  const megabytes = tamanho / (1024 * 1024);

  return `${megabytes.toLocaleString("pt-BR", {
    maximumFractionDigits: 1,
  })} MB`;
}

function formatarMoeda(valor) {
  return new Intl.NumberFormat("pt-BR", {
    style: "currency",
    currency: "BRL",
  }).format(valor);
}

function formatarNumeroOrdem(id) {
  return String(id).padStart(4, "0");
}

export default function OrdensServicoPage() {
  const [agendamentos, setAgendamentos] = useState([]);
  const [ordensServico, setOrdensServico] = useState([]);
  const [carregando, setCarregando] = useState(true);
  const [erro, setErro] = useState("");
  const [atualizacao, setAtualizacao] = useState(0);
  const [filtro, setFiltro] = useState("EM_ANDAMENTO");
  const [busca, setBusca] = useState("");
  const [avisoLista, setAvisoLista] = useState("");

  useEffect(() => {
    const controller = new AbortController();

    async function carregar() {
      setCarregando(true);
      setErro("");

      try {
        const [listaAgendamentos, listaOrdensServico] = await Promise.all([
          listarAgendamentos("", "", controller.signal),
          listarOrdensServico(controller.signal),
        ]);

        if (!controller.signal.aborted) {
          setAgendamentos(listaAgendamentos);
          setOrdensServico(listaOrdensServico);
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

    carregar();

    return () => controller.abort();
  }, [atualizacao]);

  function atualizarLista() {
    setAtualizacao((atual) => atual + 1);
  }

  function atualizarOrdem(ordemAtualizada) {
    // A OS pode sair do filtro atual (ex.: entregue): avisa em vez de sumir.
    setAvisoLista(
      correspondeFiltro(ordemAtualizada, filtro)
        ? ""
        : `OS #${formatarNumeroOrdem(ordemAtualizada.id)} agora está como "${
            situacoes[ordemAtualizada.status] || ordemAtualizada.status
          }". Selecione a situação "Todas" para consultá-la.`,
    );

    setOrdensServico((atuais) =>
      atuais.map((ordem) =>
        ordem.id === ordemAtualizada.id ? ordemAtualizada : ordem,
      ),
    );
  }

  function aoSalvarOrdem(ordemServico) {
    setOrdensServico((atuais) => [ordemServico, ...atuais]);

    setAgendamentos((atuais) =>
      atuais.map((agendamento) =>
        agendamento.id === ordemServico.agendamentoId
          ? { ...agendamento, status: "RECEBIDO" }
          : agendamento,
      ),
    );
  }

  const termoBusca = normalizarTexto(busca);
  const ordensFiltradas = ordensServico.filter(
    (ordem) =>
      correspondeFiltro(ordem, filtro) && correspondeBusca(ordem, termoBusca),
  );

  const agendamentosPendentes = agendamentos.filter(
    (agendamento) => agendamento.status === "AGENDADO",
  );

  return (
    <div className="pagina">
      <header className="cabecalho-pagina">
        <p className="etiqueta">OFICINA</p>
        <h1>Ordens de serviço</h1>
        <p>Receba veículos, registre diagnósticos e acompanhe os orçamentos.</p>
      </header>

      {carregando && (
        <p className="aviso" role="status">
          Carregando ordens de serviço...
        </p>
      )}

      {!carregando && erro && (
        <div className="aviso aviso-erro" role="alert">
          <p>{erro}</p>

          <button type="button" onClick={atualizarLista}>
            Tentar novamente
          </button>
        </div>
      )}

      {!carregando && !erro && (
        <>
          <RecebimentoForm
            agendamentos={agendamentosPendentes}
            onSalvo={aoSalvarOrdem}
          />

          <section aria-labelledby="titulo-lista-os">
            <div className="cabecalho-lista">
              <h2 id="titulo-lista-os">Ordens de serviço</h2>

              <button
                type="button"
                className="botao-secundario"
                onClick={atualizarLista}
              >
                Atualizar lista
              </button>
            </div>

            <div className="grade-formulario filtros-os">
              <div className="campo">
                <label htmlFor="filtro-situacao-os">Situação</label>
                <select
                  id="filtro-situacao-os"
                  value={filtro}
                  onChange={(evento) => {
                    setFiltro(evento.target.value);
                    setAvisoLista("");
                  }}
                >
                  {filtros.map((item) => (
                    <option key={item.valor} value={item.valor}>
                      {item.texto}
                    </option>
                  ))}
                </select>
              </div>

              <div className="campo">
                <label htmlFor="busca-os">Cliente, veículo ou número da OS</label>
                <input
                  id="busca-os"
                  type="search"
                  value={busca}
                  onChange={(evento) => setBusca(evento.target.value)}
                  placeholder="Ex.: Maria, Scooter ou 0014"
                />
              </div>
            </div>

            {avisoLista && (
              <p className="mensagem-sucesso" role="status">
                {avisoLista}
              </p>
            )}

            <p className="resumo" role="status">
              {ordensFiltradas.length} de {ordensServico.length} ordem(ns) de
              serviço
            </p>

            {ordensServico.length === 0 ? (
              <p className="aviso">Nenhuma ordem de serviço registrada.</p>
            ) : ordensFiltradas.length === 0 ? (
              <p className="aviso">
                Nenhuma ordem de serviço encontrada com esses filtros.
              </p>
            ) : (
              <ul className="lista-clientes lista-ordens">
                {ordensFiltradas.map((ordemServico) => {
                  const videoEntradaUrl =
                    ordemServico.videoEntradaUrl || ordemServico.videoUrl;

                  const videoEntradaTamanho = ordemServico.videoTamanho;
                  const videoSaidaUrl = ordemServico.videoSaidaUrl;

                  return (
                    <li className="cartao-os" key={ordemServico.id}>
                      <header className="cabecalho-os">
                        <div>
                          <p className="identificador-os">
                            OS #{formatarNumeroOrdem(ordemServico.id)}
                          </p>

                          <h2>{ordemServico.clienteNome}</h2>

                          <p className="resumo-os">
                            {ordemServico.veiculoMarca}{" "}
                            {ordemServico.veiculoModelo}
                            {" · Mecânico: "}
                            {ordemServico.mecanicoNome}
                          </p>
                        </div>

                        <span
                          className={`situacao-os ${
                            classesSituacao[ordemServico.status] || ""
                          }`}
                        >
                          {situacoes[ordemServico.status] ||
                            ordemServico.status}
                        </span>
                      </header>

                      <dl className="detalhes-os">
                        <dt>Entrada na oficina</dt>
                        <dd>
                          {formatarRegistro(
                            ordemServico.recebidoEm,
                            ordemServico.autoria?.recebimento,
                          )}
                        </dd>

                        <dt>Veículo atendido</dt>
                        <dd>
                          {ordemServico.veiculoMarca}{" "}
                          {ordemServico.veiculoModelo}
                        </dd>

                        <dt>Mecânico responsável</dt>
                        <dd>{ordemServico.mecanicoNome}</dd>

                        <dt>Relato do cliente</dt>
                        <dd className="observacoes-cliente">
                          {ordemServico.relatoCliente}
                        </dd>

                        <dt>Carregador recebido</dt>
                        <dd>
                          {ordemServico.carregadorRecebido
                            ? "Recebido"
                            : "Não recebido"}
                        </dd>

                        <dt>Itens recebidos</dt>
                        <dd className="observacoes-cliente">
                          {ordemServico.acessoriosRecebidos}
                        </dd>

                        {ordemServico.observacoesRecebimento && (
                          <>
                            <dt>Condições no recebimento</dt>
                            <dd className="observacoes-cliente">
                              {ordemServico.observacoesRecebimento}
                            </dd>
                          </>
                        )}

                        {ordemServico.diagnostico && (
                          <>
                            <dt>Diagnóstico técnico</dt>
                            <dd className="observacoes-cliente">
                              {ordemServico.diagnostico}
                            </dd>

                            <dt>Orçamento</dt>
                            <dd className="observacoes-cliente">
                              {ordemServico.descricaoOrcamento}
                              {" — "}
                              {formatarMoeda(ordemServico.valorOrcamento)}
                            </dd>

                            <dt>Orçamento registrado em</dt>
                            <dd>
                              {formatarRegistro(
                                ordemServico.orcamentoEnviadoEm,
                                ordemServico.autoria?.orcamento,
                              )}
                            </dd>
                          </>
                        )}

                        {ordemServico.decisaoOrcamentoEm && (
                          <>
                            {ordemServico.orcamentoAprovado != null && (
                              <>
                                <dt>Decisão do cliente</dt>
                                <dd>
                                  {ordemServico.orcamentoAprovado
                                    ? "Orçamento aprovado"
                                    : "Orçamento reprovado — veículo devolvido sem execução do serviço"}
                                </dd>
                              </>
                            )}

                            <dt>Decisão registrada em</dt>
                            <dd>
                              {formatarRegistro(
                                ordemServico.decisaoOrcamentoEm,
                                ordemServico.autoria?.decisao,
                              )}
                            </dd>

                            {ordemServico.observacaoDecisao && (
                              <>
                                <dt>Observação do cliente</dt>
                                <dd className="observacoes-cliente">
                                  {ordemServico.observacaoDecisao}
                                </dd>
                              </>
                            )}
                          </>
                        )}

                        {ordemServico.execucaoIniciadaEm && (
                          <>
                            <dt>Serviço iniciado em</dt>
                            <dd>
                              {formatarRegistro(
                                ordemServico.execucaoIniciadaEm,
                                ordemServico.autoria?.inicioExecucao,
                              )}
                            </dd>
                          </>
                        )}

                        {ordemServico.concluidoEm && (
                          <>
                            <dt>Serviço concluído em</dt>
                            <dd>
                              {formatarRegistro(
                                ordemServico.concluidoEm,
                                ordemServico.autoria?.conclusao,
                              )}
                            </dd>

                            {ordemServico.observacoesConclusao && (
                              <>
                                <dt>Serviço realizado</dt>
                                <dd className="observacoes-cliente">
                                  {ordemServico.observacoesConclusao}
                                </dd>
                              </>
                            )}
                          </>
                        )}

                        <dt>Vídeo de vistoria de entrada</dt>
                        <dd>
                          {videoEntradaUrl
                            ? formatarVideo(
                                videoEntradaTamanho,
                                ordemServico.autoria?.recebimento,
                              )
                            : "Nenhum vídeo anexado"}
                        </dd>

                        {ordemServico.status === "ENTREGUE" && (
                          <>
                            <dt>
                              {ordemServico.orcamentoAprovado === false
                                ? "Responsável pela devolução"
                                : "Responsável pela entrega"}
                            </dt>
                            <dd>{ordemServico.entreguePor}</dd>

                            <dt>
                              {ordemServico.orcamentoAprovado === false
                                ? "Veículo devolvido em"
                                : "Veículo entregue em"}
                            </dt>
                            <dd>
                              {formatarRegistro(
                                ordemServico.entregueEm,
                                ordemServico.autoria?.entrega,
                              )}
                            </dd>

                            <dt>Vídeo de vistoria de saída</dt>
                            <dd>
                              {videoSaidaUrl
                                ? formatarVideo(
                                    ordemServico.videoSaidaTamanho,
                                    ordemServico.autoria?.entrega,
                                  )
                                : "Nenhum vídeo anexado"}
                            </dd>
                          </>
                        )}
                      </dl>

                      {videoEntradaUrl && (
                        <div className="acoes-formulario acoes-cliente">
                          <a
                            className="link-botao botao-secundario"
                            href={videoEntradaUrl}
                          >
                            Baixar vídeo de entrada
                          </a>
                        </div>
                      )}

                      {videoSaidaUrl && (
                        <div className="acoes-formulario acoes-cliente">
                          <a
                            className="link-botao botao-secundario"
                            href={videoSaidaUrl}
                          >
                            Baixar vídeo de saída
                          </a>
                        </div>
                      )}

                      {ordemServico.status === "EM_DIAGNOSTICO" && (
                        <DiagnosticoOrcamentoForm
                          ordemServico={ordemServico}
                          onSalvo={atualizarOrdem}
                        />
                      )}

                      {ordemServico.status === "AGUARDANDO_APROVACAO" && (
                        <DecisaoOrcamentoForm
                          ordemServico={ordemServico}
                          onSalvo={atualizarOrdem}
                        />
                      )}

                      {(ordemServico.status === "APROVADO" ||
                        ordemServico.status === "EM_EXECUCAO") && (
                        <ExecucaoConclusaoForm
                          ordemServico={ordemServico}
                          onSalvo={atualizarOrdem}
                        />
                      )}

                      {(ordemServico.status === "CONCLUIDO" ||
                        ordemServico.status === "AGUARDANDO_DEVOLUCAO") && (
                        <EntregaForm
                          ordemServico={ordemServico}
                          devolucao={
                            ordemServico.status === "AGUARDANDO_DEVOLUCAO"
                          }
                          onSalvo={atualizarOrdem}
                        />
                      )}
                    </li>
                  );
                })}
              </ul>
            )}
          </section>
        </>
      )}
    </div>
  );
}

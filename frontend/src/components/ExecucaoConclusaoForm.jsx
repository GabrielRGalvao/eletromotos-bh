import { useState } from 'react'
import {
  concluirOrdemServico,
  iniciarExecucao,
} from '../services/ordemServicoService'
import { mensagemErro } from '../services/api'
import useConfirmacao from '../hooks/useConfirmacao'

export default function ExecucaoConclusaoForm({
  ordemServico,
  onSalvo,
}) {
  const [observacoesConclusao, setObservacoesConclusao] =
    useState('')
  const [salvando, setSalvando] = useState(false)
  const [erro, setErro] = useState('')
  const [confirmar, dialogoConfirmacao] = useConfirmacao()

  async function iniciar() {
    if (salvando) return

    const confirmou = await confirmar({
      titulo: 'Iniciar execução',
      mensagem: `Iniciar a execução do serviço da OS #${ordemServico.id}? O início fica registrado no histórico.`,
      textoConfirmar: 'Iniciar execução',
    })

    if (!confirmou) return

    setSalvando(true)
    setErro('')

    try {
      const salva = await iniciarExecucao(ordemServico.id)
      onSalvo(salva)
    } catch (error) {
      setErro(mensagemErro(error))
    } finally {
      setSalvando(false)
    }
  }

  async function concluir(evento) {
    evento.preventDefault()
    if (salvando) return

    setSalvando(true)
    setErro('')

    try {
      const salva = await concluirOrdemServico(
        ordemServico.id,
        {
          observacoesConclusao:
            observacoesConclusao.trim() || null,
        }
      )

      onSalvo(salva)
    } catch (error) {
      setErro(mensagemErro(error))
    } finally {
      setSalvando(false)
    }
  }

  if (ordemServico.status === 'APROVADO') {
    return (
      <section className="formulario-cartao">
        {dialogoConfirmacao}

        <h3>Execução do serviço</h3>

        <button
          type="button"
          className="botao-sucesso"
          disabled={salvando}
          onClick={iniciar}
        >
          {salvando
            ? 'Iniciando...'
            : 'Iniciar execução do serviço'}
        </button>

        {erro && (
          <p className="erro-campo" role="alert">
            {erro}
          </p>
        )}
      </section>
    )
  }

  return (
    <form
      className="formulario-cartao"
      onSubmit={concluir}
      noValidate
    >
      <h3>Conclusão técnica do serviço</h3>

      <p>
        Depois da conclusão, o veículo fica pronto para a entrega ao cliente.
      </p>

      <fieldset disabled={salvando}>
        <div className="campo">
          <label htmlFor={`conclusao-${ordemServico.id}`}>
            Serviço realizado — opcional
          </label>

          <textarea
            id={`conclusao-${ordemServico.id}`}
            value={observacoesConclusao}
            onChange={(evento) => {
              setObservacoesConclusao(evento.target.value)
              setErro('')
            }}
            rows={3}
            maxLength={5000}
          />
        </div>

        <button type="submit" className="botao-sucesso">
          {salvando
            ? 'Concluindo...'
            : 'Registrar conclusão do serviço'}
        </button>
      </fieldset>

      {erro && (
        <p className="erro-campo" role="alert">
          {erro}
        </p>
      )}
    </form>
  )
}
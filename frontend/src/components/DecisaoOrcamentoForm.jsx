import { useState } from 'react'
import {
  registrarDecisaoOrcamento,
} from '../services/ordemServicoService'
import { mensagemErro } from '../services/api'
import useConfirmacao from '../hooks/useConfirmacao'

export default function DecisaoOrcamentoForm({
  ordemServico,
  onSalvo,
}) {
  const [observacao, setObservacao] = useState('')
  const [salvando, setSalvando] = useState(false)
  const [erro, setErro] = useState('')
  const [confirmar, dialogoConfirmacao] = useConfirmacao()

  async function registrarDecisao(aprovado) {
    if (salvando) return

    // A decisão fica registrada no histórico e não pode ser alterada depois.
    const confirmou = await confirmar(
      aprovado
        ? {
            titulo: 'Aprovar orçamento',
            mensagem:
              'Confirmar a aprovação do orçamento pelo cliente? A decisão fica registrada no histórico e não pode ser alterada.',
            textoConfirmar: 'Aprovar orçamento',
          }
        : {
            titulo: 'Reprovar orçamento',
            mensagem:
              'Confirmar a reprovação do orçamento pelo cliente? O serviço não será executado e o veículo seguirá para devolução. A decisão não pode ser alterada.',
            textoConfirmar: 'Reprovar orçamento',
            perigo: true,
          }
    )

    if (!confirmou) return

    setSalvando(true)
    setErro('')

    try {
      const salva = await registrarDecisaoOrcamento(
        ordemServico.id,
        {
          aprovado,
          observacao: observacao.trim() || null,
        }
      )

      onSalvo(salva)
    } catch (error) {
      setErro(mensagemErro(error))
    } finally {
      setSalvando(false)
    }
  }

  return (
    <section className="formulario-cartao">
      {dialogoConfirmacao}

      <h3>Decisão do cliente</h3>

      <div className="campo">
        <label htmlFor={`decisao-${ordemServico.id}`}>
          Observação da decisão — opcional
        </label>

        <textarea
          id={`decisao-${ordemServico.id}`}
          value={observacao}
          onChange={(evento) => {
            setObservacao(evento.target.value)
            setErro('')
          }}
          rows={3}
          maxLength={5000}
          disabled={salvando}
        />
      </div>

      <div className="acoes-formulario">
        <button
          type="button"
          className="botao-sucesso"
          disabled={salvando}
          onClick={() => registrarDecisao(true)}
        >
          {salvando ? 'Salvando...' : 'Aprovar orçamento'}
        </button>

        <button
          type="button"
          className="botao-perigo"
          disabled={salvando}
          onClick={() => registrarDecisao(false)}
        >
          {salvando ? 'Salvando...' : 'Reprovar orçamento'}
        </button>
      </div>

      {erro && (
        <p className="erro-campo" role="alert">
          {erro}
        </p>
      )}
    </section>
  )
}
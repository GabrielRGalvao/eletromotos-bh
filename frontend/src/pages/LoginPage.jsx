import { useState } from "react";
import { entrar } from "../services/authService";
import { mensagemErro } from "../services/api";

export default function LoginPage({ aoEntrar, aviso = "" }) {
  const [email, setEmail] = useState("");
  const [senha, setSenha] = useState("");
  const [erro, setErro] = useState("");
  const [enviando, setEnviando] = useState(false);
  const [avisoVisivel, setAvisoVisivel] = useState(aviso);

  async function enviar(evento) {
    evento.preventDefault();

    if (enviando) return;

    if (!email.trim() || !senha) {
      setErro("Informe o e-mail e a senha.");
      return;
    }

    setErro("");
    setAvisoVisivel("");
    setEnviando(true);

    try {
      const usuario = await entrar({ email: email.trim(), senha });
      aoEntrar(usuario);
    } catch (erroAtual) {
      // 401 (credenciais), 429 (muitas tentativas) e falhas de conexão chegam
      // aqui com a mensagem própria de cada caso; o e-mail digitado é mantido.
      setErro(mensagemErro(erroAtual));
      setSenha("");
    } finally {
      setEnviando(false);
    }
  }

  return (
    <main className="tela-login">
      <form className="cartao-login" onSubmit={enviar} noValidate>
        <p className="etiqueta">ACESSO RESTRITO</p>
        <h1>EletroMotos BH</h1>
        <p>Entre para acessar a gestão da oficina.</p>

        {avisoVisivel && (
          <p className="aviso" role="status">
            {avisoVisivel}
          </p>
        )}

        <fieldset disabled={enviando}>
          <div className="campo">
            <label htmlFor="email">E-mail</label>
            <input
              id="email"
              type="email"
              autoComplete="email"
              value={email}
              onChange={(evento) => setEmail(evento.target.value)}
              maxLength={255}
              required
            />
          </div>

          <div className="campo">
            <label htmlFor="senha">Senha</label>
            <input
              id="senha"
              type="password"
              autoComplete="current-password"
              value={senha}
              onChange={(evento) => setSenha(evento.target.value)}
              maxLength={200}
              required
            />
          </div>

          {erro && (
            <p className="erro-campo" role="alert">
              {erro}
            </p>
          )}

          <button type="submit">{enviando ? "Entrando..." : "Entrar"}</button>
        </fieldset>
      </form>
    </main>
  );
}

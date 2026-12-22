// Mesmas regras do backend: de 8 a 72 caracteres e até 72 bytes em UTF-8,
// limite do BCrypt (letras acentuadas ocupam mais de um byte).
export const SENHA_MINIMO = 8;
export const SENHA_MAXIMO = 72;

export const AJUDA_SENHA =
  "De 8 a 72 caracteres. Letras acentuadas contam em dobro no limite.";

/** Mensagem de erro da senha, ou "" quando ela é válida. */
export function validarSenha(senha) {
  if (!senha) return "Informe a senha";

  if (senha.length < SENHA_MINIMO) {
    return `A senha deve ter pelo menos ${SENHA_MINIMO} caracteres`;
  }

  if (new TextEncoder().encode(senha).length > SENHA_MAXIMO) {
    return "A senha é longa demais. Use até 72 caracteres sem acentos ou uma senha mais curta";
  }

  return "";
}

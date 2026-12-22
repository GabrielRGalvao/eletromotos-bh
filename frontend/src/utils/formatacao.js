// Datas e horas sempre no fuso da oficina, independentemente do computador.
const FUSO_OFICINA = "America/Sao_Paulo";

const formatoDataHora = new Intl.DateTimeFormat("pt-BR", {
  dateStyle: "short",
  timeStyle: "short",
  timeZone: FUSO_OFICINA,
});

/** Instante ISO (ex.: 2026-12-22T13:00:00Z) em "22/12/2026 10:00". */
export function formatarDataHora(dataHora) {
  return dataHora ? formatoDataHora.format(new Date(dataHora)) : "Não informado";
}

/** Data ISO sem horário (ex.: 2026-12-22) em "22/12/2026". */
export function formatarData(data) {
  return data ? data.split("-").reverse().join("/") : "";
}

/** Data de hoje na oficina, no formato aceito por <input type="date">. */
export function hojeNaOficina() {
  // en-CA formata como AAAA-MM-DD.
  return new Intl.DateTimeFormat("en-CA", { timeZone: FUSO_OFICINA }).format(
    new Date(),
  );
}

// Regras do vídeo de vistoria, iguais às do backend (VideoVistoriaStorage):
// o tipo informado pelo navegador precisa ser MP4, WebM ou MOV, até 100 MB.

export const TIPOS_VIDEO_ACEITOS = ["video/mp4", "video/webm", "video/quicktime"];

export const ACEITAR_VIDEO = TIPOS_VIDEO_ACEITOS.join(",");

export const TAMANHO_MAXIMO_VIDEO = 100 * 1024 * 1024;

export const AJUDA_VIDEO = "Opcional. Formatos MP4, WebM ou MOV, até 100 MB.";

/** Mensagem de erro do vídeo escolhido, ou "" quando ele é válido (ou ausente). */
export function validarVideo(video) {
  if (!video) return "";

  if (!TIPOS_VIDEO_ACEITOS.includes(video.type)) {
    return "Envie um vídeo MP4, WebM ou MOV.";
  }

  if (video.size > TAMANHO_MAXIMO_VIDEO) {
    return "O vídeo deve ter no máximo 100 MB.";
  }

  return "";
}

// Testes dos utilitários com o executor nativo do Node (node --test).
import { describe, test } from "node:test";
import assert from "node:assert/strict";
import { validarSenha } from "./senha.js";
import { validarVideo, TAMANHO_MAXIMO_VIDEO } from "./video.js";
import { formatarData, formatarDataHora, hojeNaOficina } from "./formatacao.js";

describe("validarSenha (mesmas regras do backend)", () => {
  test("exige de 8 caracteres a 72 bytes", () => {
    assert.match(validarSenha(""), /Informe/);
    assert.match(validarSenha("1234567"), /pelo menos 8/);
    assert.equal(validarSenha("12345678"), "");
    assert.equal(validarSenha("a".repeat(72)), "");
    assert.match(validarSenha("a".repeat(73)), /longa demais/);
  });

  test("conta bytes UTF-8: 40 letras acentuadas passam de 72 bytes", () => {
    assert.match(validarSenha("ã".repeat(40)), /longa demais/);
    assert.equal(validarSenha("ã".repeat(36)), "");
  });
});

describe("validarVideo (mesmas regras do backend)", () => {
  const video = (type, size = 1000, name = "v.mp4") => ({ type, size, name });

  test("aceita MP4, WebM e MOV e dispensa vídeo ausente", () => {
    assert.equal(validarVideo(null), "");
    assert.equal(validarVideo(video("video/mp4")), "");
    assert.equal(validarVideo(video("video/webm")), "");
    assert.equal(validarVideo(video("video/quicktime")), "");
  });

  test("recusa outro tipo mesmo com extensão de vídeo, como o backend", () => {
    assert.match(validarVideo(video("", 1000, "gravacao.mov")), /MP4, WebM ou MOV/);
    assert.match(validarVideo(video("text/html", 1000, "x.mp4")), /MP4, WebM ou MOV/);
  });

  test("limita a 100 MB", () => {
    assert.equal(validarVideo(video("video/mp4", TAMANHO_MAXIMO_VIDEO)), "");
    assert.match(validarVideo(video("video/mp4", TAMANHO_MAXIMO_VIDEO + 1)), /100 MB/);
  });
});

describe("formatação no fuso da oficina", () => {
  test("data e hora em America/Sao_Paulo", () => {
    assert.equal(formatarDataHora("2026-12-22T13:05:00Z"), "22/12/2026, 10:05");
    assert.equal(formatarDataHora(null), "Não informado");
  });

  test("data ISO em dd/mm/aaaa", () => {
    assert.equal(formatarData("2026-12-22"), "22/12/2026");
  });

  test("hoje no formato do campo de data", () => {
    assert.match(hojeNaOficina(), /^\d{4}-\d{2}-\d{2}$/);
  });
});

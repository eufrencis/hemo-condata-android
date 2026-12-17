package br.com.hemocondata.parser;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import br.com.hemocondata.model.Hemograma;

import static org.junit.Assert.*;

/**
 * Simula o que o OCR devolve para o laudo 8756: a coluna dos nomes, a dos valores e a dos
 * percentuais como pedaços separados, com a foto inclinada e em tamanhos diferentes.
 */
public class ReconstrutorLinhasTest {

    // {nome, valor e unidade, percentual (ou null)} na ordem do laudo
    private static final String[][] LINHAS_8756 = {
            {"WBC", "9.67 [10^3/uL]", null},
            {"RBC", "5.78 + [10^6/uL]", null},
            {"HGB", "15.3 [g/dL]", null},
            {"HCT", "45.1 [%]", null},
            {"MCV", "78.0 - [fL]", null},
            {"MCH", "26.5 [pg]", null},
            {"MCHC", "33.9 [g/dL]", null},
            {"PLT", "228 [10^3/uL]", null},
            {"RDW-SD", "41.2 [fL]", null},
            {"RDW-CV", "14.3 [%]", null},
            {"MPV", "9.6 [fL]", null},
            {"NEUT", "7.24 + [10^3/uL]", "74.9 + [%]"},
            {"LYMPH", "1.50 [10^3/uL]", "15.5 - [%]"},
            {"MONO", "0.85 + [10^3/uL]", "8.8 [%]"},
            {"EO", "0.07 [10^3/uL]", "0.7 [%]"},
            {"BASO", "0.01 [10^3/uL]", "0.1 [%]"},
            {"IG", "0.01 [10^3/uL]", "0.1 [%]"},
    };

    /**
     * Monta os pedaços como nas fotos do WhatsApp (591 x 1280 px, escala 1), com a folha girada:
     * distância entre linhas de 22 px e letra de 14 px. Com a tolerância fixa antiga de 28 px,
     * duas linhas vizinhas eram juntadas ("WBC RBC 5.78 ... 9.67"), que foi o erro do laudo 8756.
     */
    private static List<ReconstrutorLinhas.Trecho> fotoDoLaudo(double grausInclinacao, double escala) {
        List<ReconstrutorLinhas.Trecho> trechos = new ArrayList<>();
        double a = Math.toRadians(grausInclinacao);
        trechos.add(trecho("Nº amostra: 143", 80, 290, 150, a, escala));
        trechos.add(trecho("Negativo", 80, 420, 100, a, escala));
        for (int i = 0; i < LINHAS_8756.length; i++) {
            double y = 485 + i * 22;
            trechos.add(trecho(LINHAS_8756[i][0], 78, y, 45, a, escala));
            trechos.add(trecho(LINHAS_8756[i][1], 180, y, 160, a, escala));
            if (LINHAS_8756[i][2] != null) {
                trechos.add(trecho(LINHAS_8756[i][2], 445, y, 120, a, escala));
            }
        }
        return trechos;
    }

    /** Retângulo (x, y, largura, 14 de altura) girado em torno da origem e ampliado. */
    private static ReconstrutorLinhas.Trecho trecho(String texto, double x, double y, double largura,
                                                    double angulo, double escala) {
        double[][] cantos = {{x, y}, {x + largura, y}, {x + largura, y + 14}, {x, y + 14}};
        double[] xs = new double[4], ys = new double[4];
        for (int i = 0; i < 4; i++) {
            double cx = cantos[i][0], cy = cantos[i][1];
            xs[i] = (cx * Math.cos(angulo) - cy * Math.sin(angulo)) * escala;
            ys[i] = (cx * Math.sin(angulo) + cy * Math.cos(angulo)) * escala;
        }
        return new ReconstrutorLinhas.Trecho(texto, xs, ys);
    }

    private static void conferir8756(String texto) {
        Hemograma h = SysmexParser.parse(texto);
        assertEquals(9670, h.leucocitosAbs);
        assertEquals("5.78", h.hemacias);
        assertEquals("15.3", h.hemoglobina);
        assertEquals("45.1", h.hematocrito);
        assertEquals("14.3", h.rdw);
        assertEquals(228000, h.plaquetas);
        assertArrayEquals(new int[]{75, 15, 9, 1, 0}, SysmexParserTest.diferencial(h));
        assertFalse("não deveria precisar dos absolutos", h.avisoAjuste.startsWith("Confira"));
    }

    @Test
    public void fotoRetaFicaComUmaLinhaPorParametro() {
        String texto = ReconstrutorLinhas.reconstruir(fotoDoLaudo(0, 1));
        assertTrue(texto.contains("WBC 9.67 [10^3/uL]\n"));
        assertTrue(texto.contains("NEUT 7.24 + [10^3/uL] 74.9 + [%]\n"));
        conferir8756(texto);
    }

    @Test
    public void fotoInclinadaParaCimaNaoMisturaLinhas() {
        String texto = ReconstrutorLinhas.reconstruir(fotoDoLaudo(-3, 1));
        assertTrue(texto, texto.contains("WBC 9.67 [10^3/uL]\n"));
        assertTrue(texto, texto.contains("LYMPH 1.50 [10^3/uL] 15.5 - [%]\n"));
        conferir8756(texto);
    }

    @Test
    public void fotoInclinadaParaBaixoNaoMisturaLinhas() {
        conferir8756(ReconstrutorLinhas.reconstruir(fotoDoLaudo(3, 1)));
    }

    @Test
    public void fotoGrandeDaCameraTambemFunciona() {
        // Foto da câmera (~4000 px): tudo 3x maior que a do WhatsApp
        conferir8756(ReconstrutorLinhas.reconstruir(fotoDoLaudo(2.5, 3)));
    }
}

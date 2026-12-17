package br.com.hemocondata.parser;

import org.junit.Test;

import br.com.hemocondata.model.Hemograma;

import static org.junit.Assert.*;

public class SysmexParserTest {

    @Test
    public void deveExtrairLaudoReal8276EFecharDiferencialEm100() {
        String textoRealFoto8276 =
                "Nº amostra: 65\n" +
                "Positivo\n" +
                "WBC 8.35 [10^3/uL]\n" +
                "RBC 4.86 [10^6/uL]\n" +
                "HGB 14.8 [g/dL]\n" +
                "HCT 41.9 [%]\n" +
                "MCV 86.2 [fL]\n" +
                "MCH 30.5 [pg]\n" +
                "MCHC 35.3 [g/dL]\n" +
                "PLT 337 [10^3/uL]\n" +
                "RDW-SD 40.5 [fL]\n" +
                "RDW-CV 12.5 [%]\n" +
                "MPV 9.9 [fL]\n" +
                "NEUT 4.74 * [10^3/uL] 56.7 * [%]\n" +
                "LYMPH 2.77 * [10^3/uL] 33.2 * [%]\n" +
                "MONO 0.71 * [10^3/uL] 8.5 * [%]\n" +
                "EO 0.09 [10^3/uL] 1.1 [%]\n" +
                "BASO 0.04 [10^3/uL] 0.5 [%]\n" +
                "IG 0.00 * [10^3/uL] 0.0 * [%]\n";

        Hemograma h = SysmexParser.parse(textoRealFoto8276);

        assertEquals(8350, h.leucocitosAbs);
        assertEquals(0, h.bastonetes);
        assertEquals(57, h.segmentados);
        assertEquals(33, h.linfocitos);
        assertEquals(9, h.monocitos);
        assertEquals(1, h.eosinofilos);
        assertEquals(0, h.basofilos);
        assertEquals(100, h.getSomaDiferencial());

        assertEquals("4.86", h.hemacias);
        assertEquals("14.8", h.hemoglobina);
        assertEquals("41.9", h.hematocrito);
        assertEquals("12.5", h.rdw);
        assertEquals(337000, h.plaquetas);
        assertTrue(h.alertaLamina);
    }

    @Test(expected = IllegalArgumentException.class)
    public void deveRejeitarQuandoNemPercentualNemAbsolutoBatem() {
        // NEUT lido errado (16.7) e sem o valor absoluto na linha para conferir
        String textoComErro =
                "WBC 8.35 [10^3/uL]\n" +
                "RBC 4.86 [10^6/uL]\n" +
                "HGB 14.8 [g/dL]\n" +
                "HCT 41.9 [%]\n" +
                "PLT 337 [10^3/uL]\n" +
                "RDW-CV 12.5 [%]\n" +
                "NEUT 16.7 [%]\n" +
                "LYMPH 33.2 [%]\n" +
                "MONO 8.5 [%]\n" +
                "EO 1.1 [%]\n" +
                "BASO 0.5 [%]\n";

        SysmexParser.parse(textoComErro);
    }

    @Test
    public void deveCorrigirPercentualLidoErradoPeloAbsoluto() {
        // OCR leu 16.7 no lugar de 56.7; o absoluto 4.74 / 8.35 = 56.8 corrige
        String texto =
                "WBC 8.35 [10^3/uL]\n" +
                "RBC 4.86 [10^6/uL]\n" +
                "HGB 14.8 [g/dL]\n" +
                "HCT 41.9 [%]\n" +
                "PLT 337 [10^3/uL]\n" +
                "RDW-CV 12.5 [%]\n" +
                "NEUT 4.74 [10^3/uL] 16.7 [%]\n" +
                "LYMPH 2.77 [10^3/uL] 33.2 [%]\n" +
                "MONO 0.71 [10^3/uL] 8.5 [%]\n" +
                "EO 0.09 [10^3/uL] 1.1 [%]\n" +
                "BASO 0.04 [10^3/uL] 0.5 [%]\n";

        Hemograma h = SysmexParser.parse(texto);
        assertEquals(57, h.segmentados);
        assertEquals(100, h.getSomaDiferencial());
        assertTrue(h.avisoAjuste, h.avisoAjuste.contains("Confira no laudo: NEUT calculado"));
    }

    @Test
    public void deveLerLaudo8720ComMarcadoresMaisEMenos() {
        String texto =
                "Nº amostra: 111\n" +
                "Positivo\n" +
                "WBC 16.75 + [10^3/uL]\n" +
                "RBC 4.58 [10^6/uL]\n" +
                "HGB 12.7 [g/dL]\n" +
                "HCT 36.9 [%]\n" +
                "MCV 80.6 - [fL]\n" +
                "MCH 27.7 [pg]\n" +
                "MCHC 34.4 [g/dL]\n" +
                "PLT 296 [10^3/uL]\n" +
                "RDW-SD 40.5 [fL]\n" +
                "RDW-CV 13.5 [%]\n" +
                "NEUT 14.89 + [10^3/uL] 88.9 + [%]\n" +
                "LYMPH 1.13 [10^3/uL] 6.7 - [%]\n" +
                "MONO 0.49 [10^3/uL] 2.9 [%]\n" +
                "EO 0.23 [10^3/uL] 1.4 [%]\n" +
                "BASO 0.01 [10^3/uL] 0.1 [%]\n" +
                "IG 0.02 [10^3/uL] 0.1 [%]\n";

        Hemograma h = SysmexParser.parse(texto);
        assertEquals("111", h.numeroAmostra);
        assertEquals(16750, h.leucocitosAbs);
        assertArrayEquals(new int[]{89, 7, 3, 1, 0}, diferencial(h));
        assertEquals("4.58", h.hemacias);
        assertEquals("12.7", h.hemoglobina);
        assertEquals("36.9", h.hematocrito);
        assertEquals("13.5", h.rdw);
        assertEquals(296000, h.plaquetas);
        assertTrue(h.alertaLamina);
    }

    @Test
    public void deveLerLaudo8756Negativo() {
        Hemograma h = SysmexParser.parse(LAUDO_8756);
        assertEquals(9670, h.leucocitosAbs);
        assertArrayEquals(new int[]{75, 15, 9, 1, 0}, diferencial(h));
        assertEquals("5.78", h.hemacias);
        assertEquals("15.3", h.hemoglobina);
        assertEquals("45.1", h.hematocrito);
        assertEquals("14.3", h.rdw);
        assertEquals(228000, h.plaquetas);
        assertTrue(h.alertaLamina); // Negativo, mas IG 0.1 > 0
    }

    @Test
    public void deveLerLaudo8748() {
        String texto =
                "Positivo\n" +
                "WBC 15.59 + [10^3/uL]\n" +
                "RBC 4.36 [10^6/uL]\n" +
                "HGB 12.8 [g/dL]\n" +
                "HCT 35.5 [%]\n" +
                "MCV 81.4 - [fL]\n" +
                "MCH 29.4 [pg]\n" +
                "MCHC 36.1 [g/dL]\n" +
                "PLT 239 [10^3/uL]\n" +
                "RDW-CV 12.7 [%]\n" +
                "NEUT 12.22 + [10^3/uL] 78.4 + [%]\n" +
                "LYMPH 1.91 [10^3/uL] 12.3 - [%]\n" +
                "MONO 1.42 + [10^3/uL] 9.1 [%]\n" +
                "EO 0.02 [10^3/uL] 0.1 [%]\n" +
                "BASO 0.02 [10^3/uL] 0.1 [%]\n" +
                "IG 0.04 [10^3/uL] 0.3 [%]\n";

        Hemograma h = SysmexParser.parse(texto);
        assertEquals(15590, h.leucocitosAbs);
        assertArrayEquals(new int[]{79, 12, 9, 0, 0}, diferencial(h));
        assertEquals(239000, h.plaquetas);
    }

    @Test
    public void deveLerLaudo8725() {
        String texto =
                "Positivo\n" +
                "WBC 6.15 [10^3/uL]\n" +
                "RBC 3.64 [10^6/uL]\n" +
                "HGB 10.4 [g/dL]\n" +
                "HCT 29.6 [%]\n" +
                "MCV 81.3 - [fL]\n" +
                "MCH 28.6 [pg]\n" +
                "MCHC 35.1 [g/dL]\n" +
                "PLT 204 [10^3/uL]\n" +
                "RDW-CV 15.2 [%]\n" +
                "NEUT 5.26 [10^3/uL] 85.5 + [%]\n" +
                "LYMPH 0.38 - [10^3/uL] 6.2 - [%]\n" +
                "MONO 0.40 [10^3/uL] 6.5 [%]\n" +
                "EO 0.10 [10^3/uL] 1.6 [%]\n" +
                "BASO 0.01 [10^3/uL] 0.2 [%]\n" +
                "IG 0.02 [10^3/uL] 0.3 [%]\n";

        Hemograma h = SysmexParser.parse(texto);
        assertEquals(6150, h.leucocitosAbs);
        assertArrayEquals(new int[]{86, 6, 6, 2, 0}, diferencial(h));
        assertEquals("10.4", h.hemoglobina);
    }

    @Test
    public void deveAceitarDefeitosComunsDoOcr() {
        // Como o OCR leu no tablet: "%" sem colchete, "[%" sem fechar, "O" no lugar de zero
        String texto =
                "WBC 9.67 [10^3/uL]\n" +
                "RBC 5.78 + [10^6/uL]\n" +
                "HGB 15.3 [g/dL]\n" +
                "HCT 45.1 [%]\n" +
                "PLT 228 [10^3/uL]\n" +
                "RDW-CV 14.3 [%]\n" +
                "NEUT 7.24 + [10^3/uL] 74.9 + %\n" +
                "LYMPH 1.50 [10^3/uL] 15.5 - [%\n" +
                "MONO 0.85 + [10^3/uL 8.8 [%]\n" +
                "EO 0.07 [10^3/uL] 0.7 [%\n" +
                "BASO O.01 [10^3/uLì 0.1 [%\n" +
                "IG 0.01 [10^3/uL 0.1 [%\n";

        Hemograma h = SysmexParser.parse(texto);
        assertArrayEquals(new int[]{75, 15, 9, 1, 0}, diferencial(h));
        assertFalse(h.avisoAjuste.contains("calculado"));
    }

    // ----- Textos exatamente como o tablet leu (prints de 17/12) -----

    /** Laudo 8748: valores do diferencial uma linha acima dos nomes (foto em perspectiva). */
    @Test
    public void deveLerLaudo8748ComLinhasDeslocadasComoNoTablet() {
        String lidoNoTablet =
                "N° amostra: 142 Adaptac\n" +
                "ID paciente: Origem:\n" +
                "Nome:\n" +
                "Comnt. amostra: 8148\n" +
                "Positivo\n" +
                "Diff.\n" +
                "WBC 15.59 + [10^3/uL]\n" +
                "RBC 4.36 [10^6/uL]\n" +
                "HGB 12.8 (g/dL]\n" +
                "HCT 35.5\n" +
                "MCV 81.4 - [fL]\n" +
                "MCH 29.4 [Pg!\n" +
                "MCHC 36.1 g/dL]\n" +
                "PLT 239 [10^3/uL]\n" +
                "RDW-SD 38.2 [fL]\n" +
                "RDW-CV 12.7 [%]\n" +
                "MPV 10.9 [fL]\n" +
                "12.22 + [10^3/uL] 78.4 + %]\n" +
                "NEUT 1.91 [10^3/uL] 12.3 - [%\n" +
                "LYMPH 1.42 + [10^3/uL 9.1\n" +
                "MONO 0.02 [10^3/uL] O.1\n" +
                "EO 0.02 [10^3/uL] 0.1\n" +
                "BASO 0.04 [10^3/uL] 0.3\n" +
                "IG\n";

        Hemograma h = SysmexParser.parse(lidoNoTablet);
        assertEquals("142", h.numeroAmostra);
        assertEquals(15590, h.leucocitosAbs);
        assertArrayEquals(new int[]{79, 12, 9, 0, 0}, diferencial(h));
        assertEquals("4.36", h.hemacias);
        assertEquals("12.8", h.hemoglobina);
        assertEquals("35.5", h.hematocrito);
        assertEquals("12.7", h.rdw);
        assertEquals(239000, h.plaquetas);
        assertTrue(h.alertaLamina);
        assertFalse(h.avisoAjuste.contains("calculado")); // usou os % do aparelho
    }

    /** Laudo 8720: % do LYMPH foi para a linha de cima e o IG ficou sozinho. */
    @Test
    public void deveLerLaudo8720ComLinhasDeslocadasComoNoTablet() {
        String lidoNoTablet =
                "N° amostra: 111 Adaptadot:\n" +
                "ID paciente: Origem:\n" +
                "Nome:\n" +
                "Comnt. amostra: 8120\n" +
                "Positivo\n" +
                "LR\n" +
                "Diff.\n" +
                "WBC 16.75 + [10^3/uL]\n" +
                "RBC 4.58 [10^6/uL]\n" +
                "HGB 12.7 [g/dL]\n" +
                "HCT 36.9 %\n" +
                "MCV 80.6 - [fL]\n" +
                "MCH 27.7 LP8\n" +
                "MCHC 34.4 g/dL]\n" +
                "PLT 296 [10^3/uL]\n" +
                "RDW- SD 40.5 [fL]\n" +
                "RDW-CV 13.5 [%]\n" +
                "MPV 9.1 [fL]\n" +
                "14.89 + [10^3/uL] 88.9 + [%1\n" +
                "NEUT 6.7 - [%\n" +
                "LYMPH 1.13 10^3/uL\n" +
                "MONO 0.49 [10^3/uL] 2.9\n" +
                "EO 0.23 [10^3/uL 1.4\n" +
                "BASO 0.01 [10^3/uL 0.1\n" +
                "0.02 [10^3/uL] 0.1\n" +
                "IG\n";

        Hemograma h = SysmexParser.parse(lidoNoTablet);
        assertEquals("111", h.numeroAmostra);
        assertEquals(16750, h.leucocitosAbs);
        assertArrayEquals(new int[]{89, 7, 3, 1, 0}, diferencial(h));
        assertEquals("4.58", h.hemacias);
        assertEquals("12.7", h.hemoglobina);
        assertEquals("36.9", h.hematocrito);
        assertEquals("13.5", h.rdw);
        assertEquals(296000, h.plaquetas);
        assertFalse(h.avisoAjuste.contains("calculado"));
    }

    /** Se o OCR trocar HGB e HCT de linha, o CHCM/HCM não batem e o laudo é recusado. */
    @Test
    public void deveRecusarEritrogramaComLinhasTrocadas() {
        String trocado =
                "WBC 9.67 [10^3/uL]\n" +
                "RBC 5.78 [10^6/uL]\n" +
                "HGB 45.1 [g/dL]\n" +   // valor do HCT
                "HCT 15.3 [%]\n" +      // valor da HGB
                "MCV 78.0 [fL]\n" +
                "MCH 26.5 [pg]\n" +
                "MCHC 33.9 [g/dL]\n" +
                "PLT 228 [10^3/uL]\n" +
                "RDW-CV 14.3 [%]\n" +
                "NEUT 7.24 [10^3/uL] 74.9 [%]\n" +
                "LYMPH 1.50 [10^3/uL] 15.5 [%]\n" +
                "MONO 0.85 [10^3/uL] 8.8 [%]\n" +
                "EO 0.07 [10^3/uL] 0.7 [%]\n" +
                "BASO 0.01 [10^3/uL] 0.1 [%]\n";
        try {
            SysmexParser.parse(trocado);
            fail("deveria recusar");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("não batem"));
        }
    }

    /** Se a ordem estiver bagunçada, % e absolutos não batem e a soma não fecha: recusa. */
    @Test(expected = IllegalArgumentException.class)
    public void deveRecusarQuandoOrdemNaoConfere() {
        String foraDeOrdem =
                "WBC 15.59 [10^3/uL]\n" +
                "RBC 4.36 [10^6/uL]\n" +
                "HGB 12.8 [g/dL]\n" +
                "HCT 35.5 [%]\n" +
                "PLT 239 [10^3/uL]\n" +
                "RDW-CV 12.7 [%]\n" +
                "MPV 10.9 [fL]\n" +
                "NEUT 1.91 [10^3/uL] 12.3 [%\n" +
                "LYMPH 1.42 [10^3/uL 9.1\n" +
                "MONO 0.02 [10^3/uL] 0.1\n" +
                "EO 0.02 [10^3/uL] 0.1\n" +
                "BASO 0.04 [10^3/uL] 0.3\n";
        SysmexParser.parse(foraDeOrdem);
    }

    /** Laudo 8756 (amostra 143) já com as linhas certas. */
    static final String LAUDO_8756 =
            "Nº amostra: 143\n" +
            "Negativo\n" +
            "WBC 9.67 [10^3/uL]\n" +
            "RBC 5.78 + [10^6/uL]\n" +
            "HGB 15.3 [g/dL]\n" +
            "HCT 45.1 [%]\n" +
            "MCV 78.0 - [fL]\n" +
            "MCH 26.5 [pg]\n" +
            "MCHC 33.9 [g/dL]\n" +
            "PLT 228 [10^3/uL]\n" +
            "RDW-SD 41.2 [fL]\n" +
            "RDW-CV 14.3 [%]\n" +
            "MPV 9.6 [fL]\n" +
            "NEUT 7.24 + [10^3/uL] 74.9 + [%]\n" +
            "LYMPH 1.50 [10^3/uL] 15.5 - [%]\n" +
            "MONO 0.85 + [10^3/uL] 8.8 [%]\n" +
            "EO 0.07 [10^3/uL] 0.7 [%]\n" +
            "BASO 0.01 [10^3/uL] 0.1 [%]\n" +
            "IG 0.01 [10^3/uL] 0.1 [%]\n";

    static int[] diferencial(Hemograma h) {
        return new int[]{h.segmentados, h.linfocitos, h.monocitos, h.eosinofilos, h.basofilos};
    }
}

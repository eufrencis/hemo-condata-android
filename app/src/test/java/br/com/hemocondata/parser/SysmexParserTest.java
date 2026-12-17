package br.com.hemocondata.parser;

import org.junit.Test;

import java.util.List;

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

        List<String> seq = h.toSequenciaCondata();
        assertEquals(15, seq.size());
        assertEquals("8350", seq.get(0));
        assertEquals("", seq.get(7));  // Plasmócitos (só TAB)
        assertEquals("", seq.get(8));  // Linfócitos Atípicos (só TAB)
        assertEquals("", seq.get(13)); // Eritoblastos (só TAB)
        assertEquals("337000", seq.get(14));
    }

    @Test(expected = IllegalArgumentException.class)
    public void deveRejeitarDiferencialComErroGrosseiroDeOcr() {
        String textoComErro =
                "WBC 8.35 [10^3/uL]\n" +
                "RBC 4.86 [10^6/uL]\n" +
                "HGB 14.8 [g/dL]\n" +
                "HCT 41.9 [%]\n" +
                "PLT 337 [10^3/uL]\n" +
                "RDW-CV 12.5 [%]\n" +
                "NEUT 4.74 [10^3/uL] 16.7 [%]\n" + // leu 16.7 em vez de 56.7
                "LYMPH 2.77 [10^3/uL] 33.2 [%]\n" +
                "MONO 0.71 [10^3/uL] 8.5 [%]\n" +
                "EO 0.09 [10^3/uL] 1.1 [%]\n" +
                "BASO 0.04 [10^3/uL] 0.5 [%]\n";

        SysmexParser.parse(textoComErro);
    }
}

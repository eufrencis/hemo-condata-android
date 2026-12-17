package br.com.hemocondata.parser;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import br.com.hemocondata.model.Hemograma;

/**
 * Extrai os parâmetros do laudo impresso do Sysmex XN-550 e aplica as regras do Condata:
 * - WBC e PLT multiplicados por 1000 (inteiros)
 * - Diferencial arredondado para inteiros fechando exatamente em 100% (Método do Maior Resto)
 * - Eritrograma mantido com ponto decimal
 * - Alerta de lâmina se detectar "Positivo" ou IG > 0
 */
public class SysmexParser {

    public static Hemograma parse(String textoOcr) {
        if (textoOcr == null || textoOcr.trim().isEmpty()) {
            throw new IllegalArgumentException("Nenhum texto foi reconhecido na imagem.");
        }

        Hemograma h = new Hemograma();

        // Nº amostra (ex: "Nº amostra: 65")
        String amostra = extrairGrupo(textoOcr, "amostra\\s*[:.]?\\s*(\\w+)");
        h.numeroAmostra = amostra;

        // Parâmetros principais
        double wbc = extrairDoubleObrigatorio(textoOcr, "WBC\\s+(\\d+[.,]\\d+)", "WBC");
        double plt = extrairDoubleObrigatorio(textoOcr, "PLT\\s+(\\d+(?:[.,]\\d+)?)", "PLT");

        h.leucocitosAbs = (int) Math.round(wbc * 1000.0);
        h.plaquetas = (int) Math.round(plt * 1000.0);

        h.hemacias = extrairTextoObrigatorio(textoOcr, "RBC\\s+(\\d+[.,]\\d+)", "RBC");
        h.hemoglobina = extrairTextoObrigatorio(textoOcr, "HGB\\s+(\\d+[.,]\\d+)", "HGB");
        h.hematocrito = extrairTextoObrigatorio(textoOcr, "HCT\\s+(\\d+[.,]\\d+)", "HCT");
        h.rdw = extrairTextoObrigatorio(textoOcr, "RDW-CV\\s+(\\d+[.,]\\d+)", "RDW-CV");

        // Diferencial percentual (pega o número antes de [%], ignorando flags como "*")
        double neut = extrairPercentual(textoOcr, "NEUT");
        double lymph = extrairPercentual(textoOcr, "LYMPH");
        double mono = extrairPercentual(textoOcr, "MONO");
        double eo = extrairPercentual(textoOcr, "EO");
        double baso = extrairPercentual(textoOcr, "BASO");
        double ig = extrairPercentual(textoOcr, "IG");

        h.alertaLamina = textoOcr.toLowerCase(Locale.ROOT).contains("positivo") || ig > 0.0;

        double somaOriginal = neut + lymph + mono + eo + baso;
        if (Math.abs(somaOriginal - 100.0) > 2.5) {
            throw new IllegalArgumentException(String.format(
                    Locale.US,
                    "Diferencial fora de 100%% (soma OCR = %.1f%%). Tire a foto mais nítida ou confira os valores.",
                    somaOriginal
            ));
        }

        int[] fechados = fecharEm100(new double[]{neut, lymph, mono, eo, baso});
        h.bastonetes = 0;
        h.segmentados = fechados[0];
        h.linfocitos = fechados[1];
        h.monocitos = fechados[2];
        h.eosinofilos = fechados[3];
        h.basofilos = fechados[4];

        h.avisoAjuste = String.format(
                Locale.US,
                "Original XN-550: NEUT %.1f | LYMPH %.1f | MONO %.1f | EO %.1f | BASO %.1f → fechado em 100%%.",
                neut, lymph, mono, eo, baso
        );

        return h;
    }

    /**
     * Arredondamento pelo Método do Maior Resto (Hamilton) garantindo soma exata = 100.
     */
    public static int[] fecharEm100(double[] valores) {
        int[] inteiros = new int[valores.length];
        double[] restos = new double[valores.length];
        int soma = 0;

        for (int i = 0; i < valores.length; i++) {
            inteiros[i] = (int) Math.floor(valores[i]);
            restos[i] = valores[i] - inteiros[i];
            soma += inteiros[i];
        }

        int faltam = 100 - soma;
        while (faltam > 0) {
            int idxMaior = 0;
            for (int i = 1; i < restos.length; i++) {
                if (restos[i] > restos[idxMaior]) {
                    idxMaior = i;
                }
            }
            inteiros[idxMaior]++;
            restos[idxMaior] = -1.0;
            faltam--;
        }

        // Caso raro de soma > 100 (ex: OCR leu 100.8)
        while (faltam < 0) {
            int idxMaiorValor = 0;
            for (int i = 1; i < inteiros.length; i++) {
                if (inteiros[i] > inteiros[idxMaiorValor]) {
                    idxMaiorValor = i;
                }
            }
            inteiros[idxMaiorValor]--;
            faltam++;
        }

        return inteiros;
    }

    private static double extrairPercentual(String texto, String sigla) {
        // Ex: "NEUT 4.74 * [10^3/uL] 56.7 * [%]"
        Pattern p = Pattern.compile(
                "(?im)^\\s*" + sigla + "\\b[^\\n]*?(\\d+[.,]\\d+)\\s*\\*?\\s*\\[%\\]"
        );
        Matcher m = p.matcher(texto);
        if (m.find()) {
            return Double.parseDouble(m.group(1).replace(",", "."));
        }

        // Fallback: pega o último número decimal da linha da sigla
        Pattern pLinha = Pattern.compile("(?im)^\\s*" + sigla + "\\b([^\\n]+)$");
        Matcher mLinha = pLinha.matcher(texto);
        if (mLinha.find()) {
            String linha = mLinha.group(1);
            Matcher mNums = Pattern.compile("(\\d+[.,]\\d+)").matcher(linha);
            String ultimo = null;
            while (mNums.find()) {
                ultimo = mNums.group(1);
            }
            if (ultimo != null) {
                return Double.parseDouble(ultimo.replace(",", "."));
            }
        }
        return 0.0;
    }

    private static double extrairDoubleObrigatorio(String texto, String regex, String nomeCampo) {
        String valor = extrairTextoObrigatorio(texto, regex, nomeCampo);
        return Double.parseDouble(valor);
    }

    private static String extrairTextoObrigatorio(String texto, String regex, String nomeCampo) {
        String valor = extrairGrupo(texto, regex);
        if (valor.isEmpty()) {
            throw new IllegalArgumentException("Não foi possível ler o campo " + nomeCampo + " na foto.");
        }
        return valor.replace(",", ".");
    }

    private static String extrairGrupo(String texto, String regex) {
        Pattern p = Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(texto);
        return m.find() ? m.group(1).trim() : "";
    }
}

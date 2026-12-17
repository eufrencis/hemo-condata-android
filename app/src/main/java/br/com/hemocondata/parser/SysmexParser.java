package br.com.hemocondata.parser;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import br.com.hemocondata.model.Hemograma;

/**
 * Extrai os parâmetros do laudo impresso do Sysmex XN-550 e aplica as regras do Comdata:
 * - WBC e PLT multiplicados por 1000 (inteiros)
 * - Diferencial arredondado para inteiros fechando exatamente em 100% (Método do Maior Resto)
 * - Eritrograma mantido com ponto decimal
 * - Alerta de lâmina se detectar "Positivo" ou IG > 0
 *
 * Tolera o que o OCR costuma fazer: marcadores "+", "-" e "*" ao lado dos valores,
 * colchetes faltando em "[%]" e a letra O no lugar do zero (O.01).
 */
public class SysmexParser {

    private static final String[] DIFERENCIAL = {"NEUT", "LYMPH", "MONO", "EO", "BASO"};

    /** Diferença máxima aceita entre a soma do diferencial e 100%. */
    private static final double TOLERANCIA_SOMA = 2.5;

    /** Diferença máxima entre o % lido e o % calculado pelos absolutos para confiar no lido. */
    private static final double TOLERANCIA_PERCENTUAL = 1.0;

    // Marcador opcional que o XN-550 imprime ao lado do valor
    private static final String MARCADOR = "\\s*[*+\\-]?\\s*";
    private static final String DECIMAL = "(\\d+[.,]\\d+)";

    public static Hemograma parse(String textoOcr) {
        if (textoOcr == null || textoOcr.trim().isEmpty()) {
            throw new IllegalArgumentException("Nenhum texto foi reconhecido na imagem.");
        }
        String texto = normalizar(textoOcr);
        Hemograma h = new Hemograma();

        // Nº amostra (ex: "Nº amostra: 65")
        h.numeroAmostra = extrairGrupo(texto, "amostra\\s*[:.]?\\s*(\\d+)");

        // Parâmetros principais (o número vem logo depois do nome)
        double wbc = Double.parseDouble(obrigatorio(texto, "WBC", DECIMAL));
        double plt = Double.parseDouble(obrigatorio(texto, "PLT", "(\\d+(?:[.,]\\d+)?)"));
        h.leucocitosAbs = (int) Math.round(wbc * 1000.0);
        h.plaquetas = (int) Math.round(plt * 1000.0);

        h.hemacias = obrigatorio(texto, "RBC", DECIMAL);
        h.hemoglobina = obrigatorio(texto, "HGB", DECIMAL);
        h.hematocrito = obrigatorio(texto, "HCT", DECIMAL);
        h.rdw = obrigatorio(texto, "RDW-CV", DECIMAL);

        // Diferencial
        double[] percentuais = lerDiferencial(texto, wbc, h);

        Double igPct = extrairPercentual(texto, "IG");
        Double igAbs = extrairAbsoluto(texto, "IG");
        boolean temIg = (igPct != null && igPct > 0.0) || (igAbs != null && igAbs > 0.0);
        h.alertaLamina = texto.toLowerCase(Locale.ROOT).contains("positivo") || temIg;

        int[] fechados = fecharEm100(percentuais);
        h.bastonetes = 0;
        h.segmentados = fechados[0];
        h.linfocitos = fechados[1];
        h.monocitos = fechados[2];
        h.eosinofilos = fechados[3];
        h.basofilos = fechados[4];

        String original = String.format(Locale.US,
                "Original XN-550: NEUT %.1f | LYMPH %.1f | MONO %.1f | EO %.1f | BASO %.1f, fechado em 100%%.",
                percentuais[0], percentuais[1], percentuais[2], percentuais[3], percentuais[4]);
        h.avisoAjuste = h.avisoAjuste.isEmpty() ? original : h.avisoAjuste + " " + original;

        return h;
    }

    /**
     * Lê os 5 percentuais. Se algum faltar ou a soma não fechar perto de 100%,
     * completa usando os valores absolutos (absoluto / WBC x 100) e deixa um aviso
     * no exame dizendo quais foram calculados.
     */
    private static double[] lerDiferencial(String texto, double wbc, Hemograma h) {
        Double[] lidos = new Double[DIFERENCIAL.length];
        boolean completo = true;
        double soma = 0;
        for (int i = 0; i < DIFERENCIAL.length; i++) {
            lidos[i] = extrairPercentual(texto, DIFERENCIAL[i]);
            if (lidos[i] == null) {
                completo = false;
            } else {
                soma += lidos[i];
            }
        }

        double[] resultado = new double[DIFERENCIAL.length];
        if (completo && Math.abs(soma - 100.0) <= TOLERANCIA_SOMA) {
            for (int i = 0; i < resultado.length; i++) resultado[i] = lidos[i];
            return resultado;
        }

        // Plano B: conferir cada percentual com o calculado pelos absolutos
        List<String> calculados = new ArrayList<>();
        soma = 0;
        for (int i = 0; i < DIFERENCIAL.length; i++) {
            Double abs = extrairAbsoluto(texto, DIFERENCIAL[i]);
            Double calculado = (abs != null && wbc > 0) ? abs / wbc * 100.0 : null;

            if (lidos[i] != null && (calculado == null
                    || Math.abs(lidos[i] - calculado) <= TOLERANCIA_PERCENTUAL)) {
                resultado[i] = lidos[i];
            } else if (calculado != null) {
                resultado[i] = Math.round(calculado * 10.0) / 10.0; // 1 casa, igual ao laudo
                calculados.add(DIFERENCIAL[i]);
            } else {
                throw new IllegalArgumentException("Não foi possível ler o " + DIFERENCIAL[i]
                        + " (nem o % nem o valor absoluto). Tire a foto de novo com a folha reta.");
            }
            soma += resultado[i];
        }

        if (Math.abs(soma - 100.0) > TOLERANCIA_SOMA) {
            throw new IllegalArgumentException(String.format(Locale.US,
                    "Diferencial fora de 100%% (soma lida = %.1f%%). Tire a foto de novo ou digite os valores.",
                    soma));
        }
        if (!calculados.isEmpty()) {
            h.avisoAjuste = "Confira no laudo: " + String.join(", ", calculados)
                    + " calculado pelo valor absoluto, porque o % não foi lido.";
        }
        return resultado;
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

    /**
     * Percentual da linha da sigla: o número decimal seguido de "%"
     * (aceita "[%]", "[%", "%]", "%" e marcador antes). Ex: "NEUT 7.24 + [10^3/uL] 74.9 + [%]".
     */
    static Double extrairPercentual(String texto, String sigla) {
        Pattern p = Pattern.compile("(?im)^\\s*" + sigla + "\\b[^\\n]*?" + DECIMAL
                + MARCADOR + "[\\[(|{]?\\s*%");
        Matcher m = p.matcher(texto);
        return m.find() ? Double.parseDouble(m.group(1).replace(",", ".")) : null;
    }

    /** Valor absoluto: o primeiro decimal logo depois da sigla. Ex: "NEUT 7.24 + [10^3/uL]". */
    static Double extrairAbsoluto(String texto, String sigla) {
        Pattern p = Pattern.compile("(?im)^\\s*" + sigla + "\\b" + MARCADOR + DECIMAL);
        Matcher m = p.matcher(texto);
        return m.find() ? Double.parseDouble(m.group(1).replace(",", ".")) : null;
    }

    /** Campo obrigatório: o número logo depois do nome (com marcador opcional entre eles). */
    private static String obrigatorio(String texto, String nome, String numero) {
        String valor = extrairGrupo(texto, "\\b" + Pattern.quote(nome) + "\\b" + MARCADOR + numero);
        if (valor.isEmpty()) {
            throw new IllegalArgumentException("Não foi possível ler o campo " + nome + " na foto.");
        }
        return valor.replace(",", ".");
    }

    private static String extrairGrupo(String texto, String regex) {
        Pattern p = Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(texto);
        return m.find() ? m.group(1).trim() : "";
    }

    /** Corrige a letra O lida no lugar do zero dentro de números (O.01, 0.O1, 1O.5). */
    static String normalizar(String texto) {
        String t = texto.replaceAll("(?<![A-Za-z])[Oo](?=[.,]\\d)", "0");
        t = t.replaceAll("(?<=\\d[.,])[Oo]", "0");
        t = t.replaceAll("(?<=[.,]\\d)[Oo]", "0");
        t = t.replaceAll("(?<=\\d)[Oo](?=[.,]\\d)", "0");
        return t;
    }
}

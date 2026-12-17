package br.com.hemocondata;

import android.content.Context;
import android.content.SharedPreferences;

import br.com.hemocondata.condata.TemposCondata;

/**
 * Configurações que precisam sobreviver ao fechar o app:
 * prefixo do pedido, tempos de digitação e último PC conectado.
 */
public class PreferenciasApp {

    private static final String ARQUIVO = "hemocondata";
    private static final String CHAVE_PREFIXO = "prefixo_pedido";
    // Tempos de digitação (ms), ajustáveis na tela
    public static final String TEMPO_APOS_PEDIDO = "pausa_pedido_ms";
    public static final String TEMPO_APOS_EXAME = "pausa_exame_ms";
    public static final String TEMPO_ENTRE_CAMPOS = "pausa_campos_ms";
    public static final String TEMPO_APOS_INCLUIR = "pausa_incluir_ms";
    private static final String CHAVE_ULTIMO_PC = "ultimo_pc_endereco";
    private static final String CHAVE_PEDIU_BATERIA = "pediu_bateria";

    public static final String PREFIXO_PADRAO = "433";

    private final SharedPreferences prefs;

    public PreferenciasApp(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE);
    }

    public String getPrefixo() {
        return prefs.getString(CHAVE_PREFIXO, PREFIXO_PADRAO);
    }

    public void setPrefixo(String prefixo) {
        prefs.edit().putString(CHAVE_PREFIXO, prefixo).apply();
    }

    /** Valor salvo de um tempo (use as constantes TEMPO_...). */
    public long getTempoMs(String chave) {
        return prefs.getLong(chave, padraoDoTempo(chave));
    }

    public void setTempoMs(String chave, long ms) {
        prefs.edit().putLong(chave, ms).apply();
    }

    /** Junta os tempos salvos para montar a sequência de digitação. */
    public TemposCondata getTempos() {
        return new TemposCondata(
                getTempoMs(TEMPO_APOS_PEDIDO),
                getTempoMs(TEMPO_APOS_EXAME),
                getTempoMs(TEMPO_ENTRE_CAMPOS),
                getTempoMs(TEMPO_APOS_INCLUIR),
                TemposCondata.PADRAO_APOS_CANCELAR_MS);
    }

    private static long padraoDoTempo(String chave) {
        switch (chave) {
            case TEMPO_APOS_PEDIDO:  return TemposCondata.PADRAO_APOS_PEDIDO_MS;
            case TEMPO_APOS_EXAME:   return TemposCondata.PADRAO_APOS_EXAME_MS;
            case TEMPO_ENTRE_CAMPOS: return TemposCondata.PADRAO_ENTRE_CAMPOS_MS;
            default:                 return TemposCondata.PADRAO_APOS_INCLUIR_MS;
        }
    }

    /** Endereço Bluetooth do último PC conectado, ou null. */
    public String getUltimoPc() {
        return prefs.getString(CHAVE_ULTIMO_PC, null);
    }

    public void setUltimoPc(String endereco) {
        prefs.edit().putString(CHAVE_ULTIMO_PC, endereco).apply();
    }

    public boolean jaPediuBateria() {
        return prefs.getBoolean(CHAVE_PEDIU_BATERIA, false);
    }

    public void marcarPediuBateria() {
        prefs.edit().putBoolean(CHAVE_PEDIU_BATERIA, true).apply();
    }
}

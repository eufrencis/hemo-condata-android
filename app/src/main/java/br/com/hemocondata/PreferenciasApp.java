package br.com.hemocondata;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Configurações que precisam sobreviver ao fechar o app:
 * prefixo do pedido, pausa depois do Incluir e último PC conectado.
 */
public class PreferenciasApp {

    private static final String ARQUIVO = "hemocondata";
    private static final String CHAVE_PREFIXO = "prefixo_pedido";
    private static final String CHAVE_PAUSA_INCLUIR = "pausa_incluir_ms";
    private static final String CHAVE_ULTIMO_PC = "ultimo_pc_endereco";
    private static final String CHAVE_PEDIU_BATERIA = "pediu_bateria";

    public static final String PREFIXO_PADRAO = "433";
    public static final long PAUSA_INCLUIR_PADRAO_MS = 2000;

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

    public long getPausaIncluirMs() {
        return prefs.getLong(CHAVE_PAUSA_INCLUIR, PAUSA_INCLUIR_PADRAO_MS);
    }

    public void setPausaIncluirMs(long ms) {
        prefs.edit().putLong(CHAVE_PAUSA_INCLUIR, ms).apply();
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

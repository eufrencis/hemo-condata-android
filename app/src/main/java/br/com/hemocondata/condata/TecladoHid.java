package br.com.hemocondata.condata;

/**
 * O que a fila precisa de um teclado. O BluetoothKeyboardManager implementa esta
 * interface no app; nos testes usamos um teclado falso que só anota as teclas.
 * Todos os métodos bloqueiam até a tecla ser enviada.
 */
public interface TecladoHid {

    boolean isConectado();

    void digitarTexto(String texto) throws InterruptedException;

    void pressionarTab() throws InterruptedException;

    void pressionarEnter() throws InterruptedException;
}

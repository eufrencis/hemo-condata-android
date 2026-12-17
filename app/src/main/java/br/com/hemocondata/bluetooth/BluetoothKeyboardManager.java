package br.com.hemocondata.bluetooth;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Gerencia o perfil nativo BluetoothHidDevice do Android (API 28+),
 * fazendo o tablet/celular atuar como um teclado Bluetooth comum no Windows.
 */
public class BluetoothKeyboardManager {

    public interface Listener {
        void onStatusChanged(boolean conectado, String mensagem);
        void onEnvioConcluido(boolean sucesso, String mensagem);
    }

    // Descriptor padrão USB/Bluetooth HID de teclado (Boot Keyboard, 8 bytes por report)
    private static final byte[] KEYBOARD_REPORT_DESCRIPTOR = new byte[]{
            0x05, 0x01,       // Usage Page (Generic Desktop)
            0x09, 0x06,       // Usage (Keyboard)
            (byte) 0xA1, 0x01,// Collection (Application)
            0x05, 0x07,       //   Usage Page (Key Codes)
            0x19, (byte) 0xE0,//   Usage Minimum (224)
            0x29, (byte) 0xE7,//   Usage Maximum (231)
            0x15, 0x00,       //   Logical Minimum (0)
            0x25, 0x01,       //   Logical Maximum (1)
            0x75, 0x01,       //   Report Size (1)
            (byte) 0x95, 0x08,//   Report Count (8)
            (byte) 0x81, 0x02,//   Input (Data, Variable, Absolute) - Modifier byte
            (byte) 0x95, 0x01,//   Report Count (1)
            0x75, 0x08,       //   Report Size (8)
            (byte) 0x81, 0x01,//   Input (Constant) - Reserved byte
            (byte) 0x95, 0x06,//   Report Count (6)
            0x75, 0x08,       //   Report Size (8)
            0x15, 0x00,       //   Logical Minimum (0)
            0x25, 0x65,       //   Logical Maximum (101)
            0x05, 0x07,       //   Usage Page (Key Codes)
            0x19, 0x00,       //   Usage Minimum (0)
            0x29, 0x65,       //   Usage Maximum (101)
            (byte) 0x81, 0x00,//   Input (Data, Array) - Key arrays (6 bytes)
            (byte) 0xC0       // End Collection
    };

    private static final byte KEY_TAB = 0x2B;
    private static final byte KEY_ENTER = 0x28;

    private final Context context;
    private final Listener listener;
    private final BluetoothAdapter bluetoothAdapter;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private BluetoothHidDevice hidDevice;
    private BluetoothDevice hostDevice;
    private boolean appRegistrado = false;

    public BluetoothKeyboardManager(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        BluetoothManager manager = (BluetoothManager) this.context.getSystemService(Context.BLUETOOTH_SERVICE);
        this.bluetoothAdapter = (manager != null) ? manager.getAdapter() : null;
    }

    @SuppressLint("MissingPermission")
    public void inicializar() {
        if (bluetoothAdapter == null) {
            notificarStatus(false, "Este aparelho não possui Bluetooth.");
            return;
        }
        if (!bluetoothAdapter.isEnabled()) {
            notificarStatus(false, "Ative o Bluetooth do aparelho.");
            return;
        }

        bluetoothAdapter.getProfileProxy(context, new BluetoothProfile.ServiceListener() {
            @Override
            public void onServiceConnected(int profile, BluetoothProfile proxy) {
                if (profile == BluetoothProfile.HID_DEVICE) {
                    hidDevice = (BluetoothHidDevice) proxy;
                    registrarAppHid();
                }
            }

            @Override
            public void onServiceDisconnected(int profile) {
                if (profile == BluetoothProfile.HID_DEVICE) {
                    hidDevice = null;
                    hostDevice = null;
                    appRegistrado = false;
                    notificarStatus(false, "Serviço Bluetooth HID desconectado.");
                }
            }
        }, BluetoothProfile.HID_DEVICE);
    }

    @SuppressLint("MissingPermission")
    private void registrarAppHid() {
        if (hidDevice == null) return;

        BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
                "HemoCondata Keyboard",
                "Teclado auxiliar para lançamento de hemograma",
                "HemoCondata",
                BluetoothHidDevice.SUBCLASS1_KEYBOARD,
                KEYBOARD_REPORT_DESCRIPTOR
        );

        hidDevice.registerApp(sdp, null, null, executor, new BluetoothHidDevice.Callback() {
            @Override
            public void onAppStatusChanged(BluetoothDevice pluggedDevice, boolean registered) {
                appRegistrado = registered;
                if (registered) {
                    notificarStatus(false, "Bluetooth pronto! Selecione o PC pareado.");
                } else {
                    hostDevice = null;
                    notificarStatus(false, "Perfil teclado HID não registrado.");
                }
            }

            @Override
            public void onConnectionStateChanged(BluetoothDevice device, int state) {
                if (state == BluetoothProfile.STATE_CONNECTED) {
                    hostDevice = device;
                    String nome = (device.getName() != null) ? device.getName() : device.getAddress();
                    notificarStatus(true, "Conectado ao PC: " + nome);
                } else if (state == BluetoothProfile.STATE_CONNECTING) {
                    notificarStatus(false, "Conectando ao PC...");
                } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                    hostDevice = null;
                    notificarStatus(false, "Desconectado. Toque em Conectar PC.");
                }
            }
        });
    }

    @SuppressLint("MissingPermission")
    public List<BluetoothDevice> listarDispositivosPareados() {
        List<BluetoothDevice> lista = new ArrayList<>();
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled()) return lista;
        Set<BluetoothDevice> pareados = bluetoothAdapter.getBondedDevices();
        if (pareados != null) {
            lista.addAll(pareados);
        }
        return lista;
    }

    @SuppressLint("MissingPermission")
    public void conectar(BluetoothDevice device) {
        if (hidDevice == null || !appRegistrado) {
            notificarStatus(false, "Aguardando registro do Bluetooth HID...");
            inicializar();
            return;
        }
        hidDevice.connect(device);
    }

    public boolean isConectado() {
        return hidDevice != null && hostDevice != null;
    }

    /**
     * Envia a sequência de campos do Condata separados por TAB.
     * Campos vazios ("") enviam apenas TAB (pulando o campo sem alterar o 0).
     */
    @SuppressLint("MissingPermission")
    public void enviarSequenciaComTab(List<String> campos, long atrasoEntreCamposMs) {
        if (!isConectado()) {
            notificarEnvio(false, "Conecte primeiro ao PC via Bluetooth.");
            return;
        }

        executor.execute(() -> {
            try {
                for (int i = 0; i < campos.size(); i++) {
                    String valor = campos.get(i);
                    if (valor != null && !valor.isEmpty()) {
                        digitarTexto(valor);
                    }

                    // Não envia TAB após o último campo (Plaquetas)
                    if (i < campos.size() - 1) {
                        Thread.sleep(atrasoEntreCamposMs);
                        enviarTecla(KEY_TAB);
                        Thread.sleep(atrasoEntreCamposMs);
                    }
                }
                notificarEnvio(true, "Hemograma digitado! Confira os valores no Condata antes de liberar.");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                notificarEnvio(false, "Envio interrompido.");
            } catch (Exception e) {
                notificarEnvio(false, "Erro ao digitar via Bluetooth: " + e.getMessage());
            }
        });
    }

    @SuppressLint("MissingPermission")
    public void enviarTextoComEnter(String texto) {
        if (!isConectado()) {
            notificarEnvio(false, "Conecte primeiro ao PC via Bluetooth.");
            return;
        }
        executor.execute(() -> {
            try {
                digitarTexto(texto);
                Thread.sleep(80);
                enviarTecla(KEY_ENTER);
                notificarEnvio(true, "Pedido enviado: " + texto);
            } catch (Exception e) {
                notificarEnvio(false, "Erro ao enviar pedido: " + e.getMessage());
            }
        });
    }

    @SuppressLint("MissingPermission")
    private void digitarTexto(String texto) throws InterruptedException {
        for (int i = 0; i < texto.length(); i++) {
            byte keyCode = charParaHidKeyCode(texto.charAt(i));
            if (keyCode != 0) {
                enviarTecla(keyCode);
                Thread.sleep(25);
            }
        }
    }

    @SuppressLint("MissingPermission")
    private void enviarTecla(byte keyCode) throws InterruptedException {
        if (hidDevice == null || hostDevice == null) return;
        byte[] keyDown = new byte[]{0, 0, keyCode, 0, 0, 0, 0, 0};
        byte[] keyUp = new byte[]{0, 0, 0, 0, 0, 0, 0, 0};
        hidDevice.sendReport(hostDevice, 0, keyDown);
        Thread.sleep(25);
        hidDevice.sendReport(hostDevice, 0, keyUp);
    }

    private byte charParaHidKeyCode(char c) {
        if (c >= '1' && c <= '9') return (byte) (0x1E + (c - '1'));
        if (c == '0') return 0x27;
        if (c == '.') return 0x37; // Ponto (funciona tanto em ABNT2 quanto em US)
        if (c == ',') return 0x36; // Vírgula
        if (c == '-') return 0x2D;
        return 0;
    }

    @SuppressLint("MissingPermission")
    public void encerrar() {
        if (hidDevice != null) {
            try {
                if (hostDevice != null) {
                    hidDevice.disconnect(hostDevice);
                }
                hidDevice.unregisterApp();
                bluetoothAdapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, hidDevice);
            } catch (Exception ignored) {
            }
        }
        executor.shutdownNow();
    }

    private void notificarStatus(boolean conectado, String msg) {
        mainHandler.post(() -> listener.onStatusChanged(conectado, msg));
    }

    private void notificarEnvio(boolean sucesso, String msg) {
        mainHandler.post(() -> listener.onEnvioConcluido(sucesso, msg));
    }
}

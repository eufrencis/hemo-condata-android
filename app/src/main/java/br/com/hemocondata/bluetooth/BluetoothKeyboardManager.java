package br.com.hemocondata.bluetooth;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppQosSettings;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import br.com.hemocondata.PreferenciasApp;
import br.com.hemocondata.condata.TecladoHid;

/**
 * Faz o tablet funcionar como teclado Bluetooth (perfil nativo BluetoothHidDevice, API 28+),
 * compatível com o handshake HID do Windows 10/11 (Report ID 1).
 *
 * Toda a lógica de conexão roda na thread principal; os métodos de digitação
 * ({@link TecladoHid}) bloqueiam e devem ser chamados numa thread de fundo.
 *
 * Se a conexão cair sem o usuário pedir, tenta reconectar ao último PC
 * a cada 5 segundos, por até 2 minutos.
 */
public class BluetoothKeyboardManager implements TecladoHid {

    public interface Listener {
        void onStatusChanged(boolean conectado, String mensagem);
    }

    private static final int REPORT_ID_KEYBOARD = 1;

    // Descriptor padrão de teclado HID com Report ID 1 (compatível com Windows 11)
    private static final byte[] KEYBOARD_REPORT_DESCRIPTOR = new byte[]{
            0x05, 0x01,       // Usage Page (Generic Desktop)
            0x09, 0x06,       // Usage (Keyboard)
            (byte) 0xA1, 0x01,// Collection (Application)
            (byte) 0x85, (byte) REPORT_ID_KEYBOARD, // Report ID (1)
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

    private static final long TECLA_PRESSIONADA_MS = 40;
    private static final long ENTRE_TECLAS_MS = 40;

    private static final long INTERVALO_RECONEXAO_MS = 5000;
    private static final int MAX_TENTATIVAS_RECONEXAO = 24; // 24 x 5 s = 2 minutos

    private final Context context;
    private final Listener listener;
    private final PreferenciasApp preferencias;
    private final BluetoothAdapter bluetoothAdapter;
    private final ExecutorService callbackExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    // Lidos pela thread de digitação, por isso volatile
    private volatile BluetoothHidDevice hidDevice;
    private volatile BluetoothDevice hostDevice;
    private volatile boolean appRegistrado = false;

    // Usados só na thread principal
    private boolean aguardandoProxy = false;
    private boolean usuarioDesconectou = false;
    private BluetoothDevice dispositivoPendente;
    private int tentativasReconexao = 0;

    private final Runnable tarefaReconectar = this::reconectar;

    public BluetoothKeyboardManager(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        this.preferencias = new PreferenciasApp(this.context);
        BluetoothManager manager = (BluetoothManager) this.context.getSystemService(Context.BLUETOOTH_SERVICE);
        this.bluetoothAdapter = (manager != null) ? manager.getAdapter() : null;
    }

    // ------------------------------------------------------------------
    // Conexão
    // ------------------------------------------------------------------

    /** Registra o teclado HID e, se já houver um PC conhecido, tenta conectar a ele. */
    @SuppressLint("MissingPermission")
    public void inicializar() {
        usuarioDesconectou = false;

        if (bluetoothAdapter == null) {
            notificarStatus(false, "Este aparelho não possui Bluetooth.");
            return;
        }
        if (!temPermissaoBluetooth()) {
            notificarStatus(false, "Permissão de Bluetooth negada. Libere nas configurações do app.");
            return;
        }
        if (!bluetoothAdapter.isEnabled()) {
            notificarStatus(false, "Ative o Bluetooth do aparelho.");
            return;
        }

        if (hidDevice != null) {
            if (appRegistrado) {
                conectarPendenteOuUltimo();
            } else {
                registrarAppHid();
            }
            return;
        }
        if (aguardandoProxy) {
            return;
        }

        aguardandoProxy = true;
        boolean pedido = bluetoothAdapter.getProfileProxy(context, new BluetoothProfile.ServiceListener() {
            @Override
            public void onServiceConnected(int profile, BluetoothProfile proxy) {
                if (profile == BluetoothProfile.HID_DEVICE) {
                    aguardandoProxy = false;
                    hidDevice = (BluetoothHidDevice) proxy;
                    registrarAppHid();
                }
            }

            @Override
            public void onServiceDisconnected(int profile) {
                if (profile == BluetoothProfile.HID_DEVICE) {
                    aguardandoProxy = false;
                    hidDevice = null;
                    hostDevice = null;
                    appRegistrado = false;
                    if (!usuarioDesconectou) {
                        notificarStatus(false, "Serviço Bluetooth do aparelho foi desligado.");
                    }
                }
            }
        }, BluetoothProfile.HID_DEVICE);

        if (!pedido) {
            aguardandoProxy = false;
            notificarStatus(false, "Este aparelho não aceita funcionar como teclado Bluetooth.");
        }
    }

    @SuppressLint("MissingPermission")
    private void registrarAppHid() {
        BluetoothHidDevice dev = hidDevice;
        if (dev == null) return;

        BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
                "HemoComdata Keyboard",
                "Teclado auxiliar para lançamento de hemograma",
                "HemoComdata",
                BluetoothHidDevice.SUBCLASS1_KEYBOARD,
                KEYBOARD_REPORT_DESCRIPTOR
        );

        BluetoothHidDeviceAppQosSettings qos = new BluetoothHidDeviceAppQosSettings(
                BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT,
                800, 9, 0, 11250, BluetoothHidDeviceAppQosSettings.MAX
        );

        boolean ok = dev.registerApp(sdp, null, qos, callbackExecutor, new BluetoothHidDevice.Callback() {
            @Override
            public void onAppStatusChanged(BluetoothDevice pluggedDevice, boolean registered) {
                mainHandler.post(() -> tratarRegistro(registered));
            }

            @Override
            public void onConnectionStateChanged(BluetoothDevice device, int state) {
                mainHandler.post(() -> tratarConexao(device, state));
            }

            @Override
            public void onGetReport(BluetoothDevice device, byte type, byte id, int bufferSize) {
                BluetoothHidDevice d = hidDevice;
                if (d != null) {
                    d.replyReport(device, type, id, new byte[8]);
                }
            }

            @Override
            public void onSetReport(BluetoothDevice device, byte type, byte id, byte[] data) {
                BluetoothHidDevice d = hidDevice;
                if (d != null) {
                    d.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS);
                }
            }

            @Override
            public void onSetProtocol(BluetoothDevice device, byte protocol) {
                BluetoothHidDevice d = hidDevice;
                if (d != null) {
                    d.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS);
                }
            }
        });

        if (!ok) {
            notificarStatus(false, "Não foi possível registrar o teclado. Feche outros apps de teclado Bluetooth.");
        }
    }

    private void tratarRegistro(boolean registrado) {
        appRegistrado = registrado;
        if (registrado) {
            if (!conectarPendenteOuUltimo()) {
                notificarStatus(false, "Teclado pronto. Toque em Conectar PC.");
            }
        } else {
            hostDevice = null;
            if (!usuarioDesconectou) {
                notificarStatus(false, "Teclado Bluetooth não registrado. Toque em Conectar PC.");
            }
        }
    }

    @SuppressLint("MissingPermission")
    private void tratarConexao(BluetoothDevice device, int state) {
        if (state == BluetoothProfile.STATE_CONNECTED) {
            hostDevice = device;
            tentativasReconexao = 0;
            mainHandler.removeCallbacks(tarefaReconectar);
            preferencias.setUltimoPc(device.getAddress());
            String nome = (device.getName() != null) ? device.getName() : device.getAddress();
            notificarStatus(true, "Conectado ao PC: " + nome);
        } else if (state == BluetoothProfile.STATE_CONNECTING) {
            notificarStatus(false, "Conectando ao PC...");
        } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
            hostDevice = null;
            if (usuarioDesconectou) {
                notificarStatus(false, "Desconectado do PC.");
            } else {
                agendarReconexao();
            }
        }
    }

    /** Conecta ao PC escolhido pelo usuário na lista de pareados. */
    @SuppressLint("MissingPermission")
    public void conectar(BluetoothDevice device) {
        usuarioDesconectou = false;
        tentativasReconexao = 0;
        mainHandler.removeCallbacks(tarefaReconectar);

        BluetoothHidDevice dev = hidDevice;
        if (dev == null || !appRegistrado) {
            // Conecta assim que o teclado terminar de registrar
            dispositivoPendente = device;
            notificarStatus(false, "Preparando o teclado Bluetooth...");
            inicializar();
            return;
        }
        if (!dev.connect(device)) {
            notificarStatus(false, "Falha ao iniciar conexão. Remova o pareamento no PC, toque em Tornar visível e pareie de novo.");
        }
    }

    /** Desconexão pedida pelo usuário: não tenta reconectar. */
    @SuppressLint("MissingPermission")
    public void desconectar() {
        usuarioDesconectou = true;
        dispositivoPendente = null;
        mainHandler.removeCallbacks(tarefaReconectar);

        BluetoothHidDevice dev = hidDevice;
        if (dev != null) {
            try {
                BluetoothDevice host = hostDevice;
                if (host != null) {
                    dev.disconnect(host);
                }
                dev.unregisterApp();
                if (bluetoothAdapter != null) {
                    bluetoothAdapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, dev);
                }
            } catch (Exception ignored) {
                // o Bluetooth pode já ter sido desligado; nada a fazer
            }
        }
        hidDevice = null;
        hostDevice = null;
        appRegistrado = false;
        aguardandoProxy = false;
        notificarStatus(false, "Desconectado do PC.");
    }

    /** Libera tudo; o objeto não pode mais ser usado depois disto. */
    public void liberar() {
        desconectar();
        callbackExecutor.shutdownNow();
    }

    /** Tenta o PC escolhido antes do registro ou, se não houver, o último PC usado. */
    @SuppressLint("MissingPermission")
    private boolean conectarPendenteOuUltimo() {
        BluetoothHidDevice dev = hidDevice;
        if (dev == null || !appRegistrado || hostDevice != null) return false;

        BluetoothDevice alvo = dispositivoPendente;
        dispositivoPendente = null;
        if (alvo == null) {
            alvo = getUltimoPc();
        }
        if (alvo == null) return false;

        notificarStatus(false, "Conectando ao PC...");
        if (!dev.connect(alvo)) {
            agendarReconexao();
        }
        return true;
    }

    private void agendarReconexao() {
        mainHandler.removeCallbacks(tarefaReconectar);
        if (usuarioDesconectou || getUltimoPc() == null) {
            notificarStatus(false, "Desconectado. Toque em Conectar PC.");
            return;
        }
        if (tentativasReconexao >= MAX_TENTATIVAS_RECONEXAO) {
            notificarStatus(false, "Não foi possível reconectar ao PC. Confira o Bluetooth do PC e toque em Conectar PC.");
            return;
        }
        tentativasReconexao++;
        notificarStatus(false, "Conexão caiu. Reconectando (" + tentativasReconexao
                + " de " + MAX_TENTATIVAS_RECONEXAO + ")...");
        mainHandler.postDelayed(tarefaReconectar, INTERVALO_RECONEXAO_MS);
    }

    @SuppressLint("MissingPermission")
    private void reconectar() {
        if (usuarioDesconectou || isConectado()) return;

        BluetoothHidDevice dev = hidDevice;
        if (dev == null || !appRegistrado) {
            inicializar(); // ao registrar, conecta sozinho ao último PC
            return;
        }
        BluetoothDevice ultimo = getUltimoPc();
        if (ultimo == null || !dev.connect(ultimo)) {
            agendarReconexao();
        }
        // Se connect() aceitou, o resultado chega em tratarConexao()
    }

    private BluetoothDevice getUltimoPc() {
        String endereco = preferencias.getUltimoPc();
        if (bluetoothAdapter == null || endereco == null || !BluetoothAdapter.checkBluetoothAddress(endereco)) {
            return null;
        }
        return bluetoothAdapter.getRemoteDevice(endereco);
    }

    @SuppressLint("MissingPermission")
    public List<BluetoothDevice> listarDispositivosPareados() {
        List<BluetoothDevice> lista = new ArrayList<>();
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled() || !temPermissaoBluetooth()) return lista;
        Set<BluetoothDevice> pareados = bluetoothAdapter.getBondedDevices();
        if (pareados != null) {
            lista.addAll(pareados);
        }
        return lista;
    }

    private boolean temPermissaoBluetooth() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true;
        return ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
    }

    // ------------------------------------------------------------------
    // Digitação (TecladoHid) - chamar fora da thread principal
    // ------------------------------------------------------------------

    @Override
    public boolean isConectado() {
        return hidDevice != null && hostDevice != null;
    }

    @Override
    public void digitarTexto(String texto) throws InterruptedException {
        for (int i = 0; i < texto.length(); i++) {
            byte keyCode = charParaHidKeyCode(texto.charAt(i));
            if (keyCode == 0) {
                throw new IllegalArgumentException("Caractere não suportado: " + texto.charAt(i));
            }
            enviarTecla(keyCode);
            Thread.sleep(ENTRE_TECLAS_MS);
        }
    }

    @Override
    public void pressionarTab() throws InterruptedException {
        enviarTecla(KEY_TAB);
    }

    @Override
    public void pressionarEnter() throws InterruptedException {
        enviarTecla(KEY_ENTER);
    }

    /**
     * Aperta e solta uma tecla. A tecla é sempre solta (finally), mesmo se a fila
     * for parada no meio; senão o PC ficaria com a tecla "presa".
     */
    @SuppressLint("MissingPermission")
    private void enviarTecla(byte keyCode) throws InterruptedException {
        BluetoothHidDevice dev = hidDevice;
        BluetoothDevice host = hostDevice;
        if (dev == null || host == null) {
            throw new IllegalStateException("A conexão com o PC caiu.");
        }
        byte[] keyDown = new byte[]{0, 0, keyCode, 0, 0, 0, 0, 0};
        byte[] keyUp = new byte[]{0, 0, 0, 0, 0, 0, 0, 0};

        if (!dev.sendReport(host, REPORT_ID_KEYBOARD, keyDown)) {
            throw new IllegalStateException("O PC não recebeu a tecla; a conexão pode ter caído.");
        }
        try {
            Thread.sleep(TECLA_PRESSIONADA_MS);
        } finally {
            dev.sendReport(host, REPORT_ID_KEYBOARD, keyUp);
        }
    }

    private byte charParaHidKeyCode(char c) {
        if (c >= '1' && c <= '9') return (byte) (0x1E + (c - '1'));
        if (c == '0') return 0x27;
        if (c == '.') return 0x37;
        if (c == ',') return 0x36;
        if (c == '-') return 0x2D;
        return 0;
    }

    private void notificarStatus(boolean conectado, String msg) {
        mainHandler.post(() -> listener.onStatusChanged(conectado, msg));
    }
}

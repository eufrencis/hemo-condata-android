package br.com.hemocondata;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.google.android.material.card.MaterialCardView;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import br.com.hemocondata.bluetooth.BluetoothKeyboardManager;
import br.com.hemocondata.model.Hemograma;
import br.com.hemocondata.parser.SysmexParser;

public class MainActivity extends AppCompatActivity {

    private static final long ATRASO_ENTRE_CAMPOS_MS = 120L;

    private TextView txtStatusBluetooth, txtAlertaLamina, txtAvisoAjuste, txtSomaDiferencial;
    private TextView txtTituloFila, txtFilaVazia;
    private LinearLayout containerFila;

    private EditText edtPrefixoPedido, edtFinalPedido;
    private EditText edtLeucocitos, edtBastonetes, edtSegmentados, edtLinfocitos,
            edtMonocitos, edtEosinofilos, edtBasofilos;
    private EditText edtHemacias, edtHemoglobina, edtHematocrito, edtRdw, edtPlaquetas;
    private Button btnDigitarCondata;

    private BluetoothKeyboardManager bluetoothManager;
    private TextRecognizer textRecognizer;
    private Uri fotoAtualUri;

    private final List<Hemograma> filaExames = new ArrayList<>();
    private Hemograma exameSelecionado = null;

    private final ActivityResultLauncher<String[]> permissaoLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result ->
                    bluetoothManager.inicializar()
            );

    private final ActivityResultLauncher<Uri> cameraLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), sucesso -> {
                if (sucesso && fotoAtualUri != null) {
                    processarImagemOcr(fotoAtualUri);
                }
            });

    private final ActivityResultLauncher<String> galeriaLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    processarImagemOcr(uri);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        inicializarViews();
        textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);

        bluetoothManager = new BluetoothKeyboardManager(this, new BluetoothKeyboardManager.Listener() {
            @Override
            public void onStatusChanged(boolean conectado, String mensagem) {
                txtStatusBluetooth.setText(mensagem);
                txtStatusBluetooth.setTextColor(conectado ? Color.parseColor("#1B5E20") : Color.parseColor("#333333"));
            }

            @Override
            public void onEnvioConcluido(boolean sucesso, String mensagem) {
                btnDigitarCondata.setEnabled(true);
                if (sucesso && exameSelecionado != null) {
                    exameSelecionado.enviado = true;
                    atualizarListaFila();
                }
                Toast.makeText(MainActivity.this, mensagem, Toast.LENGTH_LONG).show();
            }
        });

        solicitarPermissoes();
        configurarBotoes();
        configurarObservadoresDiferencial();
        atualizarListaFila();
    }

    private void inicializarViews() {
        txtStatusBluetooth = findViewById(R.id.txtStatusBluetooth);
        txtAlertaLamina = findViewById(R.id.txtAlertaLamina);
        txtAvisoAjuste = findViewById(R.id.txtAvisoAjuste);
        txtSomaDiferencial = findViewById(R.id.txtSomaDiferencial);

        txtTituloFila = findViewById(R.id.txtTituloFila);
        txtFilaVazia = findViewById(R.id.txtFilaVazia);
        containerFila = findViewById(R.id.containerFila);

        edtPrefixoPedido = findViewById(R.id.edtPrefixoPedido);
        edtFinalPedido = findViewById(R.id.edtFinalPedido);

        edtLeucocitos = findViewById(R.id.edtLeucocitos);
        edtBastonetes = findViewById(R.id.edtBastonetes);
        edtSegmentados = findViewById(R.id.edtSegmentados);
        edtLinfocitos = findViewById(R.id.edtLinfocitos);
        edtMonocitos = findViewById(R.id.edtMonocitos);
        edtEosinofilos = findViewById(R.id.edtEosinofilos);
        edtBasofilos = findViewById(R.id.edtBasofilos);

        edtHemacias = findViewById(R.id.edtHemacias);
        edtHemoglobina = findViewById(R.id.edtHemoglobina);
        edtHematocrito = findViewById(R.id.edtHematocrito);
        edtRdw = findViewById(R.id.edtRdw);
        edtPlaquetas = findViewById(R.id.edtPlaquetas);

        btnDigitarCondata = findViewById(R.id.btnDigitarCondata);
    }

    private void configurarBotoes() {
        findViewById(R.id.btnTornarVisivel).setOnClickListener(v -> tornarVisivelParaPareamento());
        findViewById(R.id.btnConectarBluetooth).setOnClickListener(v -> abrirSeletorDispositivoBluetooth());
        findViewById(R.id.btnCamera).setOnClickListener(v -> abrirCamera());
        findViewById(R.id.btnGaleria).setOnClickListener(v -> galeriaLauncher.launch("image/*"));

        findViewById(R.id.btnLimparCampos).setOnClickListener(v -> {
            limparFormulario();
            Toast.makeText(this, "Campos limpos.", Toast.LENGTH_SHORT).show();
        });

        findViewById(R.id.btnLimparFila).setOnClickListener(v -> {
            if (filaExames.isEmpty()) {
                Toast.makeText(this, "A fila já está vazia.", Toast.LENGTH_SHORT).show();
                return;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Limpar Fila de Exames")
                    .setMessage("Deseja excluir todos os " + filaExames.size() + " exames da fila?")
                    .setPositiveButton("Excluir Tudo", (dialog, which) -> {
                        filaExames.clear();
                        limparFormulario();
                        atualizarListaFila();
                        Toast.makeText(this, "Fila limpa.", Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("Cancelar", null)
                    .show();
        });

        findViewById(R.id.btnDigitarPedido).setOnClickListener(v -> {
            String pedidoCompleto = edtPrefixoPedido.getText().toString().trim()
                    + edtFinalPedido.getText().toString().trim();
            if (pedidoCompleto.isEmpty()) {
                Toast.makeText(this, "Informe o número do pedido.", Toast.LENGTH_SHORT).show();
                return;
            }
            if (exameSelecionado != null) {
                exameSelecionado.finalPedido = edtFinalPedido.getText().toString().trim();
                atualizarListaFila();
            }
            bluetoothManager.enviarTextoComEnter(pedidoCompleto);
        });

        btnDigitarCondata.setOnClickListener(v -> enviarHemogramaAtual());
    }

    private void solicitarPermissoes() {
        List<String> faltantes = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            faltantes.add(Manifest.permission.CAMERA);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                faltantes.add(Manifest.permission.BLUETOOTH_CONNECT);
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                faltantes.add(Manifest.permission.BLUETOOTH_SCAN);
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED) {
                faltantes.add(Manifest.permission.BLUETOOTH_ADVERTISE);
            }
        }
        if (faltantes.isEmpty()) {
            bluetoothManager.inicializar();
        } else {
            permissaoLauncher.launch(faltantes.toArray(new String[0]));
        }
    }

    private void abrirCamera() {
        try {
            File fotoFile = File.createTempFile("laudo_xn550_", ".jpg", getCacheDir());
            fotoAtualUri = FileProvider.getUriForFile(
                    this,
                    getPackageName() + ".fileprovider",
                    fotoFile
            );
            cameraLauncher.launch(fotoAtualUri);
        } catch (IOException e) {
            Toast.makeText(this, "Erro ao preparar câmera: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void processarImagemOcr(Uri uri) {
        try {
            InputImage image = InputImage.fromFilePath(this, uri);
            textRecognizer.process(image)
                    .addOnSuccessListener(visionText -> {
                        String textoOrdenado = reconstruirLinhasHorizontais(visionText);
                        try {
                            Hemograma h = SysmexParser.parse(textoOrdenado);
                            filaExames.add(0, h);
                            exameSelecionado = h;
                            preencherFormulario(h);
                            atualizarListaFila();
                            Toast.makeText(this, "Laudo adicionado à fila! Confira os valores.", Toast.LENGTH_SHORT).show();
                        } catch (Exception ex) {
                            new AlertDialog.Builder(this)
                                    .setTitle("Falha na leitura do laudo")
                                    .setMessage(ex.getMessage() + "\n\nTexto lido:\n" + textoOrdenado)
                                    .setPositiveButton("OK", null)
                                    .show();
                        }
                    })
                    .addOnFailureListener(e ->
                            Toast.makeText(this, "Erro no OCR: " + e.getMessage(), Toast.LENGTH_LONG).show()
                    );
        } catch (IOException e) {
            Toast.makeText(this, "Erro ao abrir imagem: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private String reconstruirLinhasHorizontais(Text visionText) {
        List<Text.Line> todasLinhas = new ArrayList<>();
        for (Text.TextBlock block : visionText.getTextBlocks()) {
            todasLinhas.addAll(block.getLines());
        }
        todasLinhas.sort(Comparator.comparingInt(line -> {
            Rect box = line.getBoundingBox();
            return box != null ? box.centerY() : 0;
        }));

        List<List<Text.Line>> linhasAgrupadas = new ArrayList<>();
        int toleranciaY = 28;

        for (Text.Line line : todasLinhas) {
            Rect box = line.getBoundingBox();
            if (box == null) continue;
            int y = box.centerY();

            boolean agrupado = false;
            for (List<Text.Line> grupo : linhasAgrupadas) {
                Rect ref = grupo.get(0).getBoundingBox();
                if (ref != null && Math.abs(ref.centerY() - y) <= toleranciaY) {
                    grupo.add(line);
                    agrupado = true;
                    break;
                }
            }
            if (!agrupado) {
                List<Text.Line> novoGrupo = new ArrayList<>();
                novoGrupo.add(line);
                linhasAgrupadas.add(novoGrupo);
            }
        }

        StringBuilder sb = new StringBuilder();
        for (List<Text.Line> grupo : linhasAgrupadas) {
            grupo.sort(Comparator.comparingInt(l -> l.getBoundingBox() != null ? l.getBoundingBox().left : 0));
            for (int i = 0; i < grupo.size(); i++) {
                if (i > 0) sb.append(" ");
                sb.append(grupo.get(i).getText());
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    private void atualizarListaFila() {
        txtTituloFila.setText("Fila de Exames (" + filaExames.size() + ")");
        txtFilaVazia.setVisibility(filaExames.isEmpty() ? View.VISIBLE : View.GONE);
        containerFila.removeAllViews();

        String prefixo = edtPrefixoPedido.getText().toString().trim();
        LayoutInflater inflater = LayoutInflater.from(this);

        for (Hemograma item : filaExames) {
            View row = inflater.inflate(R.layout.item_exame_fila, containerFila, false);
            MaterialCardView card = row.findViewById(R.id.cardItemFila);
            TextView txtTitulo = row.findViewById(R.id.txtTituloItem);
            TextView txtResumo = row.findViewById(R.id.txtResumoItem);
            TextView txtStatus = row.findViewById(R.id.txtStatusItem);
            Button btnExcluir = row.findViewById(R.id.btnExcluirItem);

            txtTitulo.setText(item.getTituloExibicao(prefixo));
            txtResumo.setText("Leuco: " + item.leucocitosAbs + " | HGB: " + item.hemoglobina + " | PLT: " + item.plaquetas);

            if (item.enviado) {
                txtStatus.setText("Enviado ✓");
                txtStatus.setTextColor(Color.parseColor("#1B5E20"));
            } else {
                txtStatus.setText("Pendente");
                txtStatus.setTextColor(Color.parseColor("#E65100"));
            }

            boolean selecionado = (exameSelecionado != null && exameSelecionado.id.equals(item.id));
            card.setStrokeColor(selecionado ? Color.parseColor("#1565C0") : Color.parseColor("#D0D7DE"));
            card.setStrokeWidth(selecionado ? 4 : 2);

            card.setOnClickListener(v -> {
                exameSelecionado = item;
                preencherFormulario(item);
                atualizarListaFila();
            });

            btnExcluir.setOnClickListener(v -> {
                filaExames.remove(item);
                if (exameSelecionado != null && exameSelecionado.id.equals(item.id)) {
                    limparFormulario();
                }
                atualizarListaFila();
            });

            containerFila.addView(row);
        }
    }

    @SuppressLint("MissingPermission")
    private void tornarVisivelParaPareamento() {
        Intent intent = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
        intent.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300);
        startActivity(intent);
    }

    @SuppressLint("MissingPermission")
    private void abrirSeletorDispositivoBluetooth() {
        List<BluetoothDevice> pareados = bluetoothManager.listarDispositivosPareados();
        if (pareados.isEmpty()) {
            Toast.makeText(this, "Nenhum PC pareado. Pareie seu notebook nas Configurações do Bluetooth primeiro.", Toast.LENGTH_LONG).show();
            return;
        }

        String[] nomes = new String[pareados.size()];
        for (int i = 0; i < pareados.size(); i++) {
            BluetoothDevice d = pareados.get(i);
            nomes[i] = (d.getName() != null ? d.getName() : "Sem nome") + " (" + d.getAddress() + ")";
        }

        new AlertDialog.Builder(this)
                .setTitle("Selecione o PC para conectar")
                .setItems(nomes, (dialog, which) -> bluetoothManager.conectar(pareados.get(which)))
                .show();
    }

    private void preencherFormulario(Hemograma h) {
        edtFinalPedido.setText(h.finalPedido != null ? h.finalPedido : "");
        edtLeucocitos.setText(String.valueOf(h.leucocitosAbs));
        edtBastonetes.setText(String.valueOf(h.bastonetes));
        edtSegmentados.setText(String.valueOf(h.segmentados));
        edtLinfocitos.setText(String.valueOf(h.linfocitos));
        edtMonocitos.setText(String.valueOf(h.monocitos));
        edtEosinofilos.setText(String.valueOf(h.eosinofilos));
        edtBasofilos.setText(String.valueOf(h.basofilos));

        edtHemacias.setText(h.hemacias);
        edtHemoglobina.setText(h.hemoglobina);
        edtHematocrito.setText(h.hematocrito);
        edtRdw.setText(h.rdw);
        edtPlaquetas.setText(String.valueOf(h.plaquetas));

        txtAlertaLamina.setVisibility(h.alertaLamina ? View.VISIBLE : View.GONE);
        txtAvisoAjuste.setText(h.avisoAjuste);
        atualizarSomaDiferencial();
    }

    private void limparFormulario() {
        exameSelecionado = null;
        edtFinalPedido.setText("");
        edtLeucocitos.setText("");
        edtBastonetes.setText("0");
        edtSegmentados.setText("");
        edtLinfocitos.setText("");
        edtMonocitos.setText("");
        edtEosinofilos.setText("");
        edtBasofilos.setText("");
        edtHemacias.setText("");
        edtHemoglobina.setText("");
        edtHematocrito.setText("");
        edtRdw.setText("");
        edtPlaquetas.setText("");
        txtAlertaLamina.setVisibility(View.GONE);
        txtAvisoAjuste.setText("");
        atualizarSomaDiferencial();
        atualizarListaFila();
    }

    private void configurarObservadoresDiferencial() {
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { atualizarSomaDiferencial(); }
        };
        edtBastonetes.addTextChangedListener(watcher);
        edtSegmentados.addTextChangedListener(watcher);
        edtLinfocitos.addTextChangedListener(watcher);
        edtMonocitos.addTextChangedListener(watcher);
        edtEosinofilos.addTextChangedListener(watcher);
        edtBasofilos.addTextChangedListener(watcher);
    }

    private int atualizarSomaDiferencial() {
        int soma = lerInt(edtBastonetes)
                + lerInt(edtSegmentados)
                + lerInt(edtLinfocitos)
                + lerInt(edtMonocitos)
                + lerInt(edtEosinofilos)
                + lerInt(edtBasofilos);

        txtSomaDiferencial.setText("Soma Diferencial: " + soma + "%");
        txtSomaDiferencial.setTextColor(soma == 100 ? Color.parseColor("#1B5E20") : Color.parseColor("#B71C1C"));
        return soma;
    }

    private void enviarHemogramaAtual() {
        int soma = atualizarSomaDiferencial();
        if (soma != 100) {
            Toast.makeText(this, "O diferencial precisa somar exatamente 100% (atual: " + soma + "%).", Toast.LENGTH_LONG).show();
            return;
        }

        Hemograma h = (exameSelecionado != null) ? exameSelecionado : new Hemograma();
        h.finalPedido = edtFinalPedido.getText().toString().trim();
        h.leucocitosAbs = lerInt(edtLeucocitos);
        h.bastonetes = lerInt(edtBastonetes);
        h.segmentados = lerInt(edtSegmentados);
        h.linfocitos = lerInt(edtLinfocitos);
        h.monocitos = lerInt(edtMonocitos);
        h.eosinofilos = lerInt(edtEosinofilos);
        h.basofilos = lerInt(edtBasofilos);
        h.hemacias = edtHemacias.getText().toString().trim().replace(",", ".");
        h.hemoglobina = edtHemoglobina.getText().toString().trim().replace(",", ".");
        h.hematocrito = edtHematocrito.getText().toString().trim().replace(",", ".");
        h.rdw = edtRdw.getText().toString().trim().replace(",", ".");
        h.plaquetas = lerInt(edtPlaquetas);

        btnDigitarCondata.setEnabled(false);
        bluetoothManager.enviarSequenciaComTab(h.toSequenciaCondata(), ATRASO_ENTRE_CAMPOS_MS);
    }

    private int lerInt(EditText edt) {
        String s = edt.getText().toString().trim();
        if (s.isEmpty()) return 0;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (bluetoothManager != null) {
            bluetoothManager.encerrar();
        }
        if (textRecognizer != null) {
            textRecognizer.close();
        }
    }
}

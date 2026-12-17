# HemoComdata (Android + Bluetooth HID)

App Android offline que lê laudos impressos do Sysmex XN-550 (OCR do Google ML Kit) e digita os resultados no Comdata funcionando como um teclado Bluetooth (`BluetoothHidDevice`), sem instalar nada no PC.

## Como abrir e rodar no tablet

1. Abra a pasta do projeto no Android Studio.
2. Aguarde o Gradle sincronizar (na primeira vez precisa de internet para baixar ML Kit e AndroidX; depois o app roda offline no tablet).
3. Ative a depuração USB no tablet (Configurações, Sobre o tablet, tocar 7 vezes em Número da compilação, Opções do desenvolvedor, Depuração USB).
4. Conecte o tablet no notebook e clique em Run.

Na primeira abertura o app pede as permissões de câmera, Bluetooth e notificações, e pede para rodar sem restrições de bateria. Aceite as duas coisas: sem isso a conexão cai quando a tela apaga.

## Conexão com o PC

1. Pareie o tablet no Bluetooth do PC (se precisar, toque em Tornar visível no app).
2. Toque em Conectar PC e escolha o PC.
3. A conexão fica num serviço em primeiro plano, com uma notificação fixa "HemoComdata". Ela continua com a tela apagada, com o tablet girado e com o app em segundo plano.
4. Se a conexão cair, o app tenta reconectar ao último PC a cada 5 segundos por até 2 minutos.
5. Para encerrar, toque em Desconectar no app ou na notificação.

## Uso diário

1. Fotografe os laudos (ou abra da galeria). Cada laudo entra no fim da fila, na ordem das fotos.
2. Em cada exame da fila, digite o final do pedido (o prefixo, ex. 433, fica salvo no aparelho e vale para todos). O exame passa de "Pedido a digitar" para "Pronto".
3. Confira os valores. Tudo o que for alterado no formulário fica salvo no exame selecionado.
4. No Comdata, clique no campo Pedido da tela de inclusão.
5. Toque em Iniciar fila e não mexa no PC até terminar.

Controles durante o envio:

- **Parar após o exame atual**: termina o exame em andamento (inclui e volta ao Pedido) e para.
- **Cancelar digitação**: durante o envio, os botões Iniciar fila e Enviar só este exame viram Cancelar digitação. A digitação para na hora e o exame em andamento fica "Interrompido"; clique em Cancelar no Comdata, deixe o cursor no Pedido e envie de novo.

**Enviar só este exame** (no card de conferência) digita o exame selecionado, aperta Incluir e para ali, sem voltar ao Pedido. Para enviar outro depois, clique em Cancelar no Comdata e deixe o cursor no Pedido.

## Tempos de digitação

Ajustáveis no card da fila, em segundos. O objetivo é ser confiável, não rápido: se o Comdata pular campos, aumente o tempo do ponto onde pulou.

| Tempo | Padrão | Quando é usado |
|---|---|---|
| Após pedido | 2 | Depois de digitar o pedido, enquanto o Comdata busca o paciente |
| Após exame | 1,5 | Depois do TAB do exame 34, enquanto abre a aba Hemograma |
| Entre campos | 0,3 | Antes e depois de cada TAB |
| Após Incluir | 2 | Depois do Enter no Incluir, enquanto o Comdata salva |

Com os padrões, cada exame leva perto de 25 segundos.

Depois de digitados, os resultados ainda passam pela conferência na hora de assinar no Comdata.

## Sequência digitada por exame

Começa com o cursor no campo Pedido:

1. Pedido (prefixo + final, 7 dígitos), sem TAB: o Comdata pula sozinho para o Exame
2. Exame `34` e TAB
3. Leucócitos Absolutos (`WBC * 1000`) e TAB
4. Mielócitos: só TAB
5. Metamielócitos: só TAB
6. Bastonetes `0` e TAB
7. Segmentados (`NEUT%` inteiro) e TAB; Neutr. Totais é preenchido pelo Comdata
8. Linfócitos, Monócitos, Eosinófilos, Basófilos (inteiros) com TAB
9. Plasmócitos: só TAB
10. Linfócitos Atípicos: só TAB
11. Hemácias, Hemoglobinas, Hematócritos, RDW (com ponto) com TAB
12. Eritoblastos: só TAB
13. Plaquetas (`PLT * 1000`) e TAB
14. Observação: só TAB
15. Incluir: ENTER
16. 3 TABs até Cancelar e ENTER: o cursor volta ao Pedido para o próximo exame

O diferencial é arredondado para inteiros fechando em exatamente 100% pelo método do maior resto. Em empate (ex. 8,5 e 0,5), sobe o que vem primeiro na ordem NEUT, LYMPH, MONO, EO, BASO.

## Estrutura do código

- `parser/ReconstrutorLinhas`: junta os pedaços do OCR em linhas, corrigindo a inclinação da foto.
- `parser/SysmexParser`: lê o texto do OCR e aplica as regras (WBC e PLT x1000, diferencial em 100%, alerta de lâmina). Aceita os marcadores + e -. Se as linhas do diferencial vierem deslocadas, lê pela ordem (NEUT, LYMPH, MONO, EO, BASO, IG) e confere cada % com absoluto / WBC. Recusa o laudo se RBC, HGB e HCT não baterem com o VCM, HCM e CHCM impressos.
- `condata/SequenciaCondata`: monta e valida a sequência de teclas acima.
- `condata/FilaEnvioCondata`: envia os exames em sequência, com parar agora e parar após atual.
- `bluetooth/BluetoothKeyboardManager`: teclado HID, conexão e reconexão automática.
- `bluetooth/HidService`: serviço em primeiro plano que mantém conexão e fila vivas.
- `model/RepositorioExames`: fila de exames em memória.
- `PreferenciasApp`: prefixo, pausa do Incluir e último PC.

Testes de unidade (`./gradlew test`): laudos reais (8276, 8720, 8725, 8748, 8756), textos exatamente como o tablet leu, foto inclinada e em tamanhos diferentes, sequência tecla por tecla e comportamento da fila.

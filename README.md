# HemoCondata (Android + Bluetooth HID)

App Android 100% offline para ler laudos impressos do **Sysmex XN-550** (via Google ML Kit OCR) e digitar automaticamente os resultados no **Condata** atuando como um **teclado Bluetooth nativo** (`BluetoothHidDevice`) — sem instalar nada no PC.

## Como abrir e rodar no seu Tablet Samsung

1. Abra o **Android Studio** no seu notebook.
2. Clique em **Open** e selecione a pasta:
   `C:\Users\FRANC\.gemini\antigravity\scratch\hemo-condata-android`
3. Aguarde o Gradle sincronizar as dependências (na primeira vez precisa de internet para baixar o ML Kit e AndroidX; depois o app roda **100% offline** no tablet).
4. Ative a **Depuração USB** no seu Tablet Samsung (*Configurações → Sobre o tablet → tocar 7x em Número da compilação → Opções do desenvolvedor → Depuração USB*).
5. Conecte o tablet via cabo USB no notebook e clique em **Run (▶)** no Android Studio para instalar o app.

## Como testar agora em casa (sem o Condata)

1. Pareie o **Tablet Samsung** no Bluetooth do seu **notebook Windows** (Configurações → Bluetooth).
2. Abra o **HemoCondata** no tablet e toque em **Conectar ao PC (Bluetooth)** → escolha o seu notebook.
3. Toque em **Ex. 8276** (ou use **Galeria** com a foto real da folha `8276`).
4. No notebook, abra o **Excel** (ou Google Sheets) e clique na célula `A1`.
5. No tablet, toque em **DIGITAR HEMOGRAMA NO CONDATA** e solte o mouse/teclado.
6. Ele vai preencher 15 colunas na sequência exata do Condata (deixando em branco as 3 colunas que correspondem a Plasmócitos, Linfócitos Atípicos e Eritoblastos).

## Sequência de envio (15 passos)

1. `Leucócitos Abs` (`WBC * 1000`) → `Tab`
2. `Bastonetes` (`0`) → `Tab`
3. `Segmentados` (`NEUT%` inteiro, fechado em 100%) → `Tab`
4. `Linfócitos` (`LYMPH%` inteiro) → `Tab`
5. `Monócitos` (`MONO%` inteiro) → `Tab`
6. `Eosinófilos` (`EO%` inteiro) → `Tab`
7. `Basófilos` (`BASO%` inteiro) → `Tab`
8. `Plasmócitos` → *apenas `Tab` (mantém `0`)*
9. `Linfócitos Atípicos` → *apenas `Tab` (mantém `0`)*
10. `Hemácias` (`RBC`, com ponto) → `Tab`
11. `Hemoglobinas` (`HGB`, com ponto) → `Tab`
12. `Hematócritos` (`HCT`, com ponto) → `Tab`
13. `RDW` (`RDW-CV`, com ponto) → `Tab`
14. `Eritoblastos` → *apenas `Tab` (mantém `0`)*
15. `Plaquetas` (`PLT * 1000`) → **PARA** (nunca clica em OK/Liberar/Assinar).

# NacaSerial — investigação completa do binário `nacaserial_win7_qt5.exe`

**Alvo:** `C:\Users\julye\Downloads\nacaserial_win7_qt5.exe`
**Ferramenta principal:** REA 6.9.0 (MCP `rea-agents`) + Ghidra 12.1.4 (+ POI/CLI REA, análise local auxiliar)
**Método:** análise estática (sem executar o alvo): inventário PE, strings, tabela COFF/DWARF, decompilação Ghidra de toda a região de código do app (118 funções), leitura do `digiroms.json` publicado pelo próprio servidor do app.

---

## Resumo executivo

É um **aplicativo Windows x64 em Qt 5.15 (estático), em espanhol, para comunicação serial com brinquedos
Digimon / V-Pet**, que também baixa e exibe uma biblioteca de **"DigiROMs"** (códigos de emulate de
cartucho) do site da comunidade **Nacatech** (`https://new.battle.nacatech.es/digiroms.json`).
Não é instalador, não é empacotado (PyInstaller/Nuitka), **não é assinado**, não tem recursos de versão/ícone,
não persiste configuração e não contém credenciais. O binário está "gordo" (48 MB) por causa do **Qt 5.15
linkado estaticamente + DWARF completo + 394.659 símbolos COFF** deixados pelo build MXE.

---

## 1. Identidade do arquivo (observado — REA)

| Campo | Valor |
|---|---|
| SHA-256 | `7d27b0349f42a5b563e3931e3b906750089a4585eef7f168c9a82d533ff50fbc` |
| Tamanho | 48.314.439 bytes (48,3 MB) |
| Formato | PE32+ x86-64, 21 seções, ImageBase `0x140000000`, EntryPoint RVA `0x1420` |
| TimeDateStamp | `2026-11-07 20:33:42Z` |
| Recursos PE | **nenhum** (sem ícone/versão) — `ev_716a80fc82ec07e791cc2547d2743187aeb2a3e1690a5fbf037c5b13d85e78ea` |
| Assinatura Authenticode | **ausente** — `ev_d363c85bd4f00ec22a1d8c7d4f540afecead13212ef2940fcb6ac673bf543160` |
| Hardening | ASLR/dynamic-base, HIGH_ENTROPY_VA, DEP/NX: ativos; CFG: ausente; sem diretório LoadConfig — `ev_45700bede7c9524075b1a7d1e6932a24ea8aebe4ccc16b76e7f4f9950cc03c13` |
| Import table | 22 DLLs / 743 imports (`msvcrt`, `ADVAPI32`, `bcrypt`, `CRYPT32`, `WS2_32`, `WLDAP32`, `USER32`, `GDI32`, `SHELL32`, `IPHLPAPI`, `OLE32`, `SECUR32`, …) — `ev_d55513bbeff4315939b54a7ecd77fed8d2483665a0a6c1e346398fb8d5a27ea8` |
| imphash (pefile) | `a7573cb756fe37f78547b3ad9259eeec` |

Seções relevantes: `.text` 17,3 MB · `.rdata` 5,2 MB · `.data` 106 KB · `.qtmetadata` · `.qtmimedatabase`
· `.debug_*` (DWARF5) · `.symtab` (394.659 símbolos).

## 2. Build / toolchain (observado)

- **Qt 5.15.19** — string exata: `Qt 5.15.19 (x86_64-little_endian-llp64 static release build; by GCC 15.3.0)`
- **GCC 15.3.0**, toolchain **MXE** `x86_64-w64-mingw32.static`
- Caminho do build do autor: **`/home/nacabaro/mxe/...`** (usuário `nacabaro`)
- Arquivos-fonte do app: `main.cpp`, `window.cpp`, `connect_serial.cpp`, `serial_worker.cpp`,
  `send_command.cpp`, `show_folder.cpp`, `downloader.cpp`, `builder.cpp`, `validator.cpp`, `serialib.cpp`
- Bibliotecas embutidas além do Qt: **libcurl** (HTTPS via Schannel nativo, HTTP/2 via nghttp2),
  zlib, bzip2, zstd, libpng, libjpeg, FreeType, HarfBuzz, **PCRE2**, **nlohmann/json 3.12.0**,
  **Boost.Format**, `serialib` (biblioteca serial de terceiros), libssh2 (dependência do curl).
- **Não há Qt Network**: o HTTP é feito por libcurl.

## 3. O que o programa faz (decompilado — Ghidra)

### Fluxo principal (`main`, `0x1400016e0`)
1. Cria `QApplication`, um `serialib` e um `QThread`.
2. Cria `SerialWorker` e move para a thread; conecta `QThread::started → SerialWorker::start`.
3. Cria e mostra `SerialWindow` ("Main Window", 900×600) e, por cima, `SerialDropdownWindow`
   ("Choose port", 200×60).
4. Conecta `SerialWorker::lineReceived → SerialWindow::appendSerialLine`.
5. `QApplication::exec()`.

### Janela principal (`SerialWindow`, `0x14000230a`)
- **Painel esquerdo (180 px, dentro de QScrollArea):** árvore de DigiROMs montada por `showFolder`
  como `QPushButton`s — botão **"Ir a raíz"**, botões de pasta e botões de ROM (`text-align: left;`).
- **Área direita:** `QPlainTextEdit` **somente leitura** (log serial, máx. 500 linhas),
  `QLineEdit` + botão **"Enviar"** (envia o texto digitado).
- Ao construir a janela: `downloadDigiRoms()` → `generateParsedTree()` → `showFolder(raiz)`.
- Clicar numa ROM **anexa o conteúdo dela ao log** (não transmite automaticamente — ver §5).

### Seleção de porta (`SerialDropdownWindow`, `0x140001aea` / `connectSerial`, `0x140003720`)
- `getSerialDevices()` → `getSerialWindows()`: tenta abrir **`COM1` até `COM98`** a **9600 baud**;
  se abrir, considera "dispositivo detectado" e imprime `Device detected over at COMx` no stdout.
  **Não há handshake/identificação** — qualquer porta COM que abra entra na lista.
- Botão **"Conectar"** chama `serialib::openDevice(porta, 115200, 8 bits, sem paridade, 1 stop)`
  → **115200 8N1** (a mensagem da UI diz "Conectado a %1 a 9600 baudios." — texto inconsistente com o código).
- Sem dispositivos: combo desabilitado com "No hay dispositivos disponibles".

### Thread serial (`SerialWorker::start`, `0x140003c40`; `processReceivedBuffer`, `0x140003d30`)
- Loop até `QThread::isInterruptionRequested`: se a porta está aberta, `readBytes(buf 256, timeout 100 ms)`.
- Recepção é **orientada a linhas**: acumula no buffer, quebra em `'\n'`, remove `'\r'` final,
  emite `lineReceived(QString)`. Linhas viram o log na tela.

### Envio (`SerialWindow::sendCommand`, `0x140003e90`)
- Pega o texto do `QLineEdit`, **acrescenta `"\r\n"`** e escreve na serial (`serialib::writeString`).

### DigiROMs (`SerialWindow` ctor → `downloadDigiRoms` `0x1400042d8`)
- Se **`digiroms.json`** existir no diretório de trabalho → `fetchDigiRomsFromFile()` (leitura local).
- Senão → **libcurl GET `https://new.battle.nacatech.es/digiroms.json`**, resposta acumulada em memória
  (`downloadCallback`), sem cache em disco; falha → exceção
  `"Failed fetching DigiROMs from NacaBattle. You may use a local digiroms.json file."`.
- Depois: `parseDigiRomJson()` → `validateDigiRom()`; estrutura validada recursivamente.

---

## 4. Formato do `digiroms.json` (observado + baixado do servidor real)

Array de nós; cada nó é objeto com **`name`**, **`type`** e **`contents`**:

```json
[
  { "name": "Barcodes", "type": "folder", "contents": [
      { "name": "V1 Rookie", "type": "folder", "contents": [
          { "name": "Gabumon", "type": "rom", "contents": "BC1-0000000000111" } ] } ] }
]
```

Regras de `validateDigiRom` (`0x140005e80`):
- nó precisa ser **objeto** (senão erro `"Cada elemento debe ser un objeto"`);
- precisa ter `name` (string), `type` (string) e `contents`;
- `type == "folder"` → `contents` **deve ser array** e cada elemento é validado recursivamente;
- `type == "rom"` → `contents` **deve ser string**;
- raiz criada por `generateParsedTree` recebe nome **"Root"**.

**Conteúdo real do servidor (verificado em 05/12/2026):** 112.724 bytes, **28 pastas de topo**,
**45 pastas**, **585 ROMs**. Exemplos de pastas de topo: `DM20 Copymon DigiROMs`, `Pen20 DigiROMs`,
`PenX/PenZ/Pendulum …`, `iC Battle DigiROMs (PCom/WiFiCom)`, `Adventure Digivice (JP)`,
`Magical Witches (Items/Cures/Curses/Clans)`, `Barcodes`, `Scan DigiROMs`.
Exemplos de conteúdo de ROM: `MW1-4D17__6000^^-4F` (Magical Witches), `BC1-0000000000111` (barcode),
`V1-0C02-1207-810E-03AE-000E-...@000E` (Jogress). Cópia salva em `digiroms_download.json`.
DNS: `new.battle.nacatech.es` → CNAME `agunimon.nacatech.es` → `31.220.84.103`.

## 5. Observações comportamentais importantes

- A ROM clicada é **apenas exibida** no log (`QPlainTextEdit::appendPlainText` em widget read-only);
  o envio real só ocorre pelo campo "Enviar" (texto digitado + CRLF). Ou seja: o operador copia/
  digita o código no campo de envio.
- A detecção de dispositivo é fraca (abrir a porta basta) e o baud de conexão (115200) diverge
  do texto da UI (9600).
- Nenhuma persistência: não chama `QSettings`/registro/arquivo de config no código do app;
  `digiroms.json` baixado não é gravado.
- Não há verificação de assinatura/integridade do JSON baixado além do parse; TLS do Windows (Schannel).
- Não foram encontrados segredos, chaves de API, telemetria, auto-update ou execução de conteúdo remoto.

## 6. Segurança (estática)

Artefato **não assinado**, sem CFG, com DWARF/símbolos e sem ofuscação — provavelmente build de
desenvolvimento/DEBUG distribuído como release ("release" só do Qt). A superfície de risco é pequena:
GET HTTPS de um JSON parseado por nlohmann/json; comunicação serial local. Não foi observada
execução de dados remotos, escrita de arquivos (fora o `digiroms.json` lido localmente) ou credenciais.

## 7. Como esta análise foi feita (reprodução)

- **REA MCP**: `open_binary`, `inspect_pe_imports`, `inspect_pe_resources`, `inspect_pe_certificates`,
  `inspect_binary_hardening`; `update_analysis_settings` (`ghidra.startup_timeout_ms=2400000`).
- **Tabela COFF/DWARF** extraída localmente: 394.659 símbolos, 39.750 funções C++ (`coff_functions.txt`),
  966 FILE symbols (`coff_sources.txt`), mapa RVA→fonte→função (`coff_function_sources.txt`).
- **Ghidra 12.1.4 via CLI REA** (o import de 48 MB excede o deadline de 15 min do cliente MCP):
  ```
  set REA_GHIDRA_STARTUP_TIMEOUT_MS=1800000
  set REA_GHIDRA_DECOMPILE_TIMEOUT_SECONDS=120
  set REA_GHIDRA_DISABLED_ANALYZERS=Decompiler Switch Analysis,Decompiler Parameter ID
  rea decompile-all nacaserial_win7_qt5.exe --output decompiled ^
      --address-start 0x140001000 --address-end 0x140007200 --limit 900 --format json
  ```
  Resultado: **118/118 funções decompiladas, 0 falhas** em `decompiled/functions/0x*.c`
  (`decompile-index.json` mapeia endereço→nome).
- Ajustes de ambiente necessários no Windows: `TEMP` = pasta do workspace (o REA cria runtime do
  Ghidra com DACL privada; o sandbox original bloqueava) e execução com acesso total.

## 8. Limitações / o que não foi feito

- **Não houve execução do binário** nem captura de tráfego serial; tudo é estático + leitura do JSON público.
- Pseudocódigo do Ghidra não é o código-fonte original; dois analisadores pesados do Ghidra foram
  desativados (documentado acima) — pode haver perda leve de precisão em tipos/jump tables.
- O JSON baixado é dado externo (não confiável), salvo apenas como amostra.
- O comportamento do "dispositivo" (formatos de comando esperados por cada brinquedo) **não** está
  no binário: o app é um terminal serial; os códigos DigiROM vêm do JSON.

## 9. Arquivos nesta pasta

| Arquivo | Conteúdo |
|---|---|
| `README.md` | este relatório |
| `strings_ascii.txt` / `strings_utf16.txt` | 619.942 / 5.148 strings com offsets |
| `coff_functions.txt` | 39.750 funções C++ (RVA + mangled) |
| `coff_sources.txt` | 966 FILE symbols (arquivos-fonte) |
| `coff_function_sources.txt` | mapa completo RVA→fonte→função |
| `coff_filesyms.txt` | nomes brutos dos FILE symbols |
| `decompiled/functions/0x*.c` | pseudocódigo Ghidra das 118 funções do app |
| `decompiled/decompile-index.json` | índice endereço→nome→arquivo |
| `decompiled/decompile-journal.jsonl` | diário por função (limitações do provider) |
| `decompile_all.log` / `decompile_all2.log` / `decompile_all3.log` | logs das tentativas REA |
| `digiroms_download.json` | cópia do JSON real servido pelo app (112.724 bytes) |

// rea decompile_all
// name: SerialDropdownWindow::connectSerial
// address: 0x140003720
// body: available
// range: 0x140003720-0x140003b0d inclusive
// range: 0x140003c27-0x140003c30 inclusive
// non_contiguous: true
// provider: Ghidra 12.1.4 (ghidra)
// analysis_profile: 9243810d1cfdf8e0943d40cca798804e568fe6a54e11415ffbc5ac67c76b80c0
// limitations: The session serves operations only after Ghidra reports default auto-analysis complete; incomplete analysis does not expose partial results.; Ghidra Program checkpoint mode is disabled: closing discards metadata edits; original executable bytes are unchanged. For stock ELF/PE/Mach-O on Linux/macOS, set REA_GHIDRA_CHECKPOINT_DIR to a private absolute directory before starting REA (restart MCP after changing its startup environment).; Cancelling an active Ghidra request terminates its ephemeral database and discards session annotations. The selected target remains open; the next provider query imports the original artifact again.; Default-space addresses use lowercase 0x-prefixed hexadecimal; other address spaces use <percent-encoded-space>:0x<hex>.; Windows Ghidra P0 accepts native x86, x86-64, ARMNT (Thumb-2) and ARM64 PE applications and DLLs, DOS MZ images, and explicitly selected raw 6502 images; managed, hostile, sensitive, and mutable-path targets are unsupported.; The Windows bridge uses authenticated IPv4 loopback because Node path-based IPC does not expose Java AF_UNIX sockets; the endpoint file contains no bearer token.; Windows sessions require the matching packaged Windows x64 native addon, local NTFS/ReFS targets and runtimes, and Windows 10 or later. Native handles enforce path admission, private DACLs, and Job Object ownership automatically.; Pseudocode is Ghidra decompiler output, not original source and not text-equivalent to Hopper output.; External functions and functions without an analyzable body return null; other decompiler failures remain explicit.
// pseudocode: provider-specific; not original source


/* SerialDropdownWindow::connectSerial(QComboBox*) */

void __thiscall SerialDropdownWindow::connectSerial(SerialDropdownWindow *this,QComboBox *param_1)

{
  serialib *psVar1;
  bool bVar2;
  char cVar3;
  int iVar4;
  undefined8 uVar5;
  undefined2 uVar6;
  QString local_d8 [36];
  undefined4 local_b4;
  QString local_b0 [8];
  QString local_a8 [8];
  QString local_a0 [12];
  undefined4 local_94;
  QString local_90 [8];
  QString local_88 [12];
  undefined4 local_7c;
  QString local_78 [8];
  QString local_70 [12];
  undefined2 local_64;
  QLatin1Char local_61;
  QString local_60 [8];
  QString local_58 [12];
  undefined4 local_4c;
  QString local_48 [8];
  QString local_40 [12];
  undefined2 local_34;
  QLatin1Char local_31;
  QString local_30 [8];
  QString local_28 [15];
  char local_19;
  
  cVar3 = QWidget::isEnabled((QWidget *)param_1);
  if ((cVar3 == '\x01') && (iVar4 = QComboBox::currentIndex(param_1), -1 < iVar4)) {
    bVar2 = false;
  }
  else {
    bVar2 = true;
  }
  if (bVar2) {
    QFlags<QMessageBox::StandardButton>::QFlags
              ((QFlags<QMessageBox::StandardButton> *)&local_b4,0x400);
    QString::QString(local_b0,"No hay dispositivos disponibles para conectar. (ERR:0)");
    QString::QString(local_a8,"Sin puerto serie");
    QMessageBox::warning(this,local_a8,local_b0,local_b4,0);
    QString::~QString(local_a8);
    QString::~QString(local_b0);
  }
  else {
    QComboBox::currentText();
    QString::toStdString_abi_cxx11_(local_d8);
    QString::~QString(local_a0);
    if (*(longlong *)(this + 0x38) == 0) {
      QFlags<QMessageBox::StandardButton>::QFlags
                ((QFlags<QMessageBox::StandardButton> *)&local_94,0x400);
      QString::QString(local_90,&DAT_14109e1c8);
      QString::QString(local_88,&DAT_14109e208);
      QMessageBox::critical(this,local_88,local_90,local_94,0);
      QString::~QString(local_88);
      QString::~QString(local_90);
    }
    else {
      psVar1 = *(serialib **)(this + 0x38);
      uVar5 = std::__cxx11::string::c_str((string *)local_d8);
      uVar6 = 0;
      local_19 = serialib::openDevice(psVar1,uVar5,0x1c200,3,0,0);
      if (local_19 == '\x01') {
        QFlags<QMessageBox::StandardButton>::QFlags
                  ((QFlags<QMessageBox::StandardButton> *)&local_4c,0x400);
        QString::QString(local_40,"Conectado a %1 a 9600 baudios.");
        QLatin1Char::QLatin1Char(&local_31,' ');
        QChar::QChar((QChar *)&local_34,local_31);
        QString::fromStdString(local_30,(string *)local_d8);
        QString::arg(local_48,local_40,local_30,0,CONCAT22(uVar6,local_34));
        QString::QString(local_28,&DAT_14109e27f);
        QMessageBox::information(this,local_28,local_48,local_4c,0);
        QString::~QString(local_28);
        QString::~QString(local_48);
        QString::~QString(local_30);
        QString::~QString(local_40);
        this[0x30] = (SerialDropdownWindow)0x1;
        QWidget::close((QWidget *)this);
      }
      else {
        QFlags<QMessageBox::StandardButton>::QFlags
                  ((QFlags<QMessageBox::StandardButton> *)&local_7c,0x400);
        QString::QString(local_70,"No se ha podido abrir %1. (ERR:2)");
        QLatin1Char::QLatin1Char(&local_61,' ');
        QChar::QChar((QChar *)&local_64,local_61);
        QString::fromStdString(local_60,(string *)local_d8);
        QString::arg(local_78,local_70,local_60,0,CONCAT22(uVar6,local_64));
        QString::QString(local_58,&DAT_14109e24a);
        QMessageBox::critical(this,local_58,local_78,local_7c,0);
        QString::~QString(local_58);
        QString::~QString(local_78);
        QString::~QString(local_60);
        QString::~QString(local_70);
      }
    }
    std::__cxx11::string::~string((string *)local_d8);
  }
  return;
}


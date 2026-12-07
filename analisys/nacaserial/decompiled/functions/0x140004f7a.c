// rea decompile_all
// name: SerialWindow::showFolder
// address: 0x140004f7a
// body: available
// range: 0x140004f7a-0x140005623 inclusive
// range: 0x14000571c-0x14000572f inclusive
// non_contiguous: true
// provider: Ghidra 12.1.4 (ghidra)
// analysis_profile: 9243810d1cfdf8e0943d40cca798804e568fe6a54e11415ffbc5ac67c76b80c0
// limitations: The session serves operations only after Ghidra reports default auto-analysis complete; incomplete analysis does not expose partial results.; Ghidra Program checkpoint mode is disabled: closing discards metadata edits; original executable bytes are unchanged. For stock ELF/PE/Mach-O on Linux/macOS, set REA_GHIDRA_CHECKPOINT_DIR to a private absolute directory before starting REA (restart MCP after changing its startup environment).; Cancelling an active Ghidra request terminates its ephemeral database and discards session annotations. The selected target remains open; the next provider query imports the original artifact again.; Default-space addresses use lowercase 0x-prefixed hexadecimal; other address spaces use <percent-encoded-space>:0x<hex>.; Windows Ghidra P0 accepts native x86, x86-64, ARMNT (Thumb-2) and ARM64 PE applications and DLLs, DOS MZ images, and explicitly selected raw 6502 images; managed, hostile, sensitive, and mutable-path targets are unsupported.; The Windows bridge uses authenticated IPv4 loopback because Node path-based IPC does not expose Java AF_UNIX sockets; the endpoint file contains no bearer token.; Windows sessions require the matching packaged Windows x64 native addon, local NTFS/ReFS targets and runtimes, and Windows 10 or later. Native handles enforce path admission, private DACLs, and Job Object ownership automatically.; Pseudocode is Ghidra decompiler output, not original source and not text-equivalent to Hopper output.; External functions and functions without an analyzable body return null; other decompiler failures remain explicit.
// pseudocode: provider-specific; not original source


/* WARNING: Removing unreachable block (ram,0x000140005433) */
/* WARNING: Removing unreachable block (ram,0x0001400050be) */
/* WARNING: Removing unreachable block (ram,0x0001400051fb) */
/* WARNING: Restarted to delay deadcode elimination for space: stack */
/* SerialWindow::showFolder(DigiRomFolder const&) */

void __thiscall SerialWindow::showFolder(SerialWindow *this,DigiRomFolder *param_1)

{
  QBoxLayout *pQVar1;
  QWidget *pQVar2;
  QPushButton *pQVar3;
  SerialWindow *local_188;
  string *local_180;
  code *local_178;
  undefined8 uStack_170;
  QString local_160 [8];
  string *local_158;
  string *local_150;
  string *local_148;
  string *local_140;
  QString local_138 [8];
  QObject local_130 [12];
  undefined4 local_124;
  QString local_120 [8];
  QString local_118 [12];
  undefined4 local_10c;
  QObject local_108 [12];
  undefined4 local_fc;
  QString local_f8 [8];
  QString local_f0 [12];
  undefined4 local_e4;
  QObject local_e0 [8];
  SerialWindow *local_d8;
  QString local_d0 [20];
  undefined4 local_bc;
  string **local_b8;
  string **local_b0;
  string **local_a8;
  string **local_a0;
  QObject *local_98;
  string *local_90;
  QWidget *local_88;
  string *local_80;
  QWidget *local_78;
  string *local_70;
  vector<DigiRomItem,std::allocator<DigiRomItem>> *local_68;
  vector<DigiRomFolder,std::allocator<DigiRomFolder>> *local_60;
  QPushButton *local_58;
  longlong *local_50;
  
  while (local_50 = (longlong *)
                    (**(code **)(**(longlong **)(this + 0x38) + 0xa0))
                              (*(undefined8 *)(this + 0x38),0), local_50 != (longlong *)0x0) {
    local_98 = (QObject *)(**(code **)(*local_50 + 0x68))(local_50);
    if (local_98 != (QObject *)0x0) {
      QWidget::hide((QWidget *)local_98);
      QObject::deleteLater(local_98);
    }
    if (local_50 != (longlong *)0x0) {
      (**(code **)(*local_50 + 8))(local_50);
    }
  }
  if (param_1 != (DigiRomFolder *)(this + 0x48)) {
    pQVar3 = operator_new(0x30);
    QString::QString(local_138,&DAT_1410a28e4);
    QPushButton::QPushButton(pQVar3,local_138,(QWidget *)0x0);
    local_58 = pQVar3;
    QString::~QString(local_138);
    local_178 = QAbstractButton::clicked;
    uStack_170 = 0;
    QObject::
    connect<void(QAbstractButton::*)(bool),SerialWindow::showFolder(DigiRomFolder_const&)::_lambda()_1_>
              (local_130,local_58,&local_178,this,this,0);
    QMetaObject::Connection::~Connection((Connection *)local_130);
    pQVar1 = *(QBoxLayout **)(this + 0x38);
    QFlags<Qt::AlignmentFlag>::QFlags((QFlags<Qt::AlignmentFlag> *)&local_124);
    QBoxLayout::addWidget(pQVar1,local_58,0,local_124);
  }
  local_60 = (vector<DigiRomFolder,std::allocator<DigiRomFolder>> *)(param_1 + 0x20);
  local_140 = (string *)std::vector<DigiRomFolder,std::allocator<DigiRomFolder>>::begin(local_60);
  local_148 = (string *)std::vector<DigiRomFolder,std::allocator<DigiRomFolder>>::end(local_60);
  while( true ) {
    local_a0 = &local_140;
    local_a8 = &local_148;
    if (local_140 == local_148) break;
    local_80 = local_140;
    pQVar3 = operator_new(0x30);
    QString::fromStdString(local_120,local_80);
    QPushButton::QPushButton(pQVar3,local_120,(QWidget *)0x0);
    local_88 = (QWidget *)pQVar3;
    QString::~QString(local_120);
    pQVar2 = local_88;
    QString::QString(local_118,"text-align: left;");
    QWidget::setStyleSheet(pQVar2,local_118);
    QString::~QString(local_118);
    pQVar1 = *(QBoxLayout **)(this + 0x38);
    QFlags<Qt::AlignmentFlag>::QFlags((QFlags<Qt::AlignmentFlag> *)&local_10c);
    QBoxLayout::addWidget(pQVar1,local_88,0,local_10c);
    QWidget::setSizePolicy(local_88,0xd,0);
    QWidget::setMinimumWidth(local_88,0);
    local_90 = local_80;
    local_178 = QAbstractButton::clicked;
    uStack_170 = 0;
    local_180 = local_80;
    local_188 = this;
    QObject::
    connect<void(QAbstractButton::*)(bool),SerialWindow::showFolder(DigiRomFolder_const&)::_lambda()_2_>
              (local_108,local_88,&local_178,this,&local_188,0);
    QMetaObject::Connection::~Connection((Connection *)local_108);
    pQVar1 = *(QBoxLayout **)(this + 0x38);
    QFlags<Qt::AlignmentFlag>::QFlags((QFlags<Qt::AlignmentFlag> *)&local_fc);
    QBoxLayout::addWidget(pQVar1,local_88,0,local_fc);
    local_140 = local_140 + 0x50;
  }
  local_68 = (vector<DigiRomItem,std::allocator<DigiRomItem>> *)(param_1 + 0x38);
  local_150 = (string *)std::vector<DigiRomItem,std::allocator<DigiRomItem>>::begin(local_68);
  local_158 = (string *)std::vector<DigiRomItem,std::allocator<DigiRomItem>>::end(local_68);
  for (; local_b0 = &local_150, local_b8 = &local_158, local_150 != local_158;
      local_150 = local_150 + 0x40) {
    local_70 = local_150;
    pQVar3 = operator_new(0x30);
    QString::fromStdString(local_f8,local_70);
    QPushButton::QPushButton(pQVar3,local_f8,(QWidget *)0x0);
    local_78 = (QWidget *)pQVar3;
    QString::~QString(local_f8);
    pQVar2 = local_78;
    QString::QString(local_f0,"text-align: left;");
    QWidget::setStyleSheet(pQVar2,local_f0);
    QString::~QString(local_f0);
    pQVar1 = *(QBoxLayout **)(this + 0x38);
    QFlags<Qt::AlignmentFlag>::QFlags((QFlags<Qt::AlignmentFlag> *)&local_e4);
    QBoxLayout::addWidget(pQVar1,local_78,0,local_e4);
    QWidget::setSizePolicy(local_78,0xd,0);
    QWidget::setMinimumWidth(local_78,0);
    QString::fromStdString(local_160,local_70 + 0x20);
    local_d8 = this;
    QString::QString(local_d0,local_160);
    local_178 = QAbstractButton::clicked;
    uStack_170 = 0;
    QObject::
    connect<void(QAbstractButton::*)(bool),SerialWindow::showFolder(DigiRomFolder_const&)::_lambda()_3_>
              (local_e0,local_78,&local_178,this,&local_d8,0);
    QMetaObject::Connection::~Connection((Connection *)local_e0);
    showFolder(DigiRomFolder_const&)::{lambda()#3}::~DigiRomFolder((_lambda___3_ *)&local_d8);
    pQVar1 = *(QBoxLayout **)(this + 0x38);
    QFlags<Qt::AlignmentFlag>::QFlags((QFlags<Qt::AlignmentFlag> *)&local_bc);
    QBoxLayout::addWidget(pQVar1,local_78,0,local_bc);
    QString::~QString(local_160);
  }
  QBoxLayout::addStretch(*(QBoxLayout **)(this + 0x38),0);
  return;
}


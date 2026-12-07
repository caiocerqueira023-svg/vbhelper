// rea decompile_all
// name: SerialDropdownWindow::SerialDropdownWindow
// address: 0x140001aea
// body: available
// range: 0x140001aea-0x140001f27 inclusive
// range: 0x14000200c-0x14000201d inclusive
// non_contiguous: true
// provider: Ghidra 12.1.4 (ghidra)
// analysis_profile: 9243810d1cfdf8e0943d40cca798804e568fe6a54e11415ffbc5ac67c76b80c0
// limitations: The session serves operations only after Ghidra reports default auto-analysis complete; incomplete analysis does not expose partial results.; Ghidra Program checkpoint mode is disabled: closing discards metadata edits; original executable bytes are unchanged. For stock ELF/PE/Mach-O on Linux/macOS, set REA_GHIDRA_CHECKPOINT_DIR to a private absolute directory before starting REA (restart MCP after changing its startup environment).; Cancelling an active Ghidra request terminates its ephemeral database and discards session annotations. The selected target remains open; the next provider query imports the original artifact again.; Default-space addresses use lowercase 0x-prefixed hexadecimal; other address spaces use <percent-encoded-space>:0x<hex>.; Windows Ghidra P0 accepts native x86, x86-64, ARMNT (Thumb-2) and ARM64 PE applications and DLLs, DOS MZ images, and explicitly selected raw 6502 images; managed, hostile, sensitive, and mutable-path targets are unsupported.; The Windows bridge uses authenticated IPv4 loopback because Node path-based IPC does not expose Java AF_UNIX sockets; the endpoint file contains no bearer token.; Windows sessions require the matching packaged Windows x64 native addon, local NTFS/ReFS targets and runtimes, and Windows 10 or later. Native handles enforce path admission, private DACLs, and Job Object ownership automatically.; Pseudocode is Ghidra decompiler output, not original source and not text-equivalent to Hopper output.; External functions and functions without an analyzable body return null; other decompiler failures remain explicit.
// pseudocode: provider-specific; not original source


/* WARNING: Removing unreachable block (ram,0x000140001e1c) */
/* WARNING: Removing unreachable block (ram,0x000140001c69) */
/* WARNING: Removing unreachable block (ram,0x000140001ebd) */
/* SerialDropdownWindow::SerialDropdownWindow(QWidget*, serialib*) */

void __thiscall
SerialDropdownWindow::SerialDropdownWindow
          (SerialDropdownWindow *this,QWidget *param_1,serialib *param_2)

{
  char cVar1;
  int iVar2;
  QComboBox *pQVar3;
  QPushButton *this_00;
  QHBoxLayout *pQVar4;
  SerialDropdownWindow *local_118;
  QComboBox *local_110;
  code *local_108;
  undefined8 local_100;
  undefined8 local_f8;
  undefined8 local_f0;
  list<std::__cxx11::string,std::allocator<std::__cxx11::string>> local_e8 [36];
  undefined4 local_c4;
  QString local_c0 [8];
  QVariant local_b8 [24];
  QString local_a0 [8];
  QVariant local_98 [24];
  QString local_80 [8];
  QString local_78 [8];
  QObject local_70 [8];
  undefined4 local_68;
  undefined4 local_64;
  string *local_60;
  QHBoxLayout *local_58;
  QPushButton *local_50;
  list<std::__cxx11::string,std::allocator<std::__cxx11::string>> *local_48;
  QComboBox *local_40;
  
  QFlags<Qt::WindowType>::QFlags((QFlags<Qt::WindowType> *)&local_c4,1);
  QWidget::QWidget((QWidget *)this,param_1,local_c4);
  *(undefined ***)this = &PTR_metaObject_141558020;
  *(undefined ***)(this + 0x10) = &PTR__SerialDropdownWindow_1415581d0;
  this[0x30] = (SerialDropdownWindow)0x0;
  *(serialib **)(this + 0x38) = param_2;
  QWidget::setWindowModality((QWidget *)this,1);
  QString::QString(local_c0,"Choose port");
  QWidget::setWindowTitle((QWidget *)this,local_c0);
  QString::~QString(local_c0);
  QWidget::setWindowFlag((QWidget *)this,3,1);
  QWidget::setWindowFlag((QWidget *)this,0x4000,0);
  QWidget::setWindowFlag((QWidget *)this,0x8000,0);
  QWidget::setFixedSize((QWidget *)this,200,0x3c);
  pQVar3 = operator_new(0x30);
  QComboBox::QComboBox(pQVar3,(QWidget *)0x0);
  local_40 = pQVar3;
  getSerialDevices_abi_cxx11_();
  local_48 = local_e8;
  local_f0 = std::__cxx11::list<std::__cxx11::string,std::allocator<std::__cxx11::string>>::begin
                       (local_48);
  local_f8 = std::__cxx11::list<std::__cxx11::string,std::allocator<std::__cxx11::string>>::end
                       (local_48);
  while (cVar1 = std::operator!=((_List_iterator *)&local_f0,(_List_iterator *)&local_f8),
        cVar1 != '\0') {
    local_60 = (string *)
               std::_List_iterator<std::__cxx11::string>::operator*
                         ((_List_iterator<std::__cxx11::string> *)&local_f0);
    pQVar3 = local_40;
    ::QVariant::QVariant(local_b8);
    QString::fromStdString(local_a0,local_60);
    QComboBox::addItem(pQVar3,local_a0,local_b8);
    QString::~QString(local_a0);
    ::QVariant::~QVariant(local_b8);
    std::_List_iterator<std::__cxx11::string>::operator++
              ((_List_iterator<std::__cxx11::string> *)&local_f0);
  }
  std::__cxx11::list<std::__cxx11::string,std::allocator<std::__cxx11::string>>::~list(local_e8);
  iVar2 = QComboBox::count(local_40);
  pQVar3 = local_40;
  if (iVar2 == 0) {
    ::QVariant::QVariant(local_98);
    QString::QString(local_80,"No hay dispositivos disponibles");
    QComboBox::addItem(pQVar3,local_80,local_98);
    QString::~QString(local_80);
    ::QVariant::~QVariant(local_98);
    QWidget::setEnabled((QWidget *)local_40,false);
  }
  this_00 = operator_new(0x30);
  QString::QString(local_78,"Conectar");
  QPushButton::QPushButton(this_00,local_78,(QWidget *)0x0);
  local_50 = this_00;
  QString::~QString(local_78);
  local_108 = QAbstractButton::clicked;
  local_100 = 0;
  local_110 = local_40;
  local_118 = this;
  QObject::
  connect<void(QAbstractButton::*)(bool),SerialDropdownWindow::SerialDropdownWindow(QWidget*,serialib*)::_lambda()_1_>
            (local_70,local_50,&local_108,this,&local_118,0);
  QMetaObject::Connection::~Connection((Connection *)local_70);
  pQVar4 = operator_new(0x20);
  QHBoxLayout::QHBoxLayout(pQVar4,(QWidget *)this);
  local_58 = pQVar4;
  QFlags<Qt::AlignmentFlag>::QFlags((QFlags<Qt::AlignmentFlag> *)&local_68);
  QBoxLayout::addWidget((QBoxLayout *)pQVar4,local_40,0,local_68);
  pQVar4 = local_58;
  QFlags<Qt::AlignmentFlag>::QFlags((QFlags<Qt::AlignmentFlag> *)&local_64);
  QBoxLayout::addWidget((QBoxLayout *)pQVar4,local_50,0,local_64);
  return;
}


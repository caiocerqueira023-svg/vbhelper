// rea decompile_all
// name: SerialWindow::SerialWindow
// address: 0x14000230a
// body: available
// range: 0x14000230a-0x140002afe inclusive
// range: 0x140002dbc-0x140002dcd inclusive
// non_contiguous: true
// provider: Ghidra 12.1.4 (ghidra)
// analysis_profile: 9243810d1cfdf8e0943d40cca798804e568fe6a54e11415ffbc5ac67c76b80c0
// limitations: The session serves operations only after Ghidra reports default auto-analysis complete; incomplete analysis does not expose partial results.; Ghidra Program checkpoint mode is disabled: closing discards metadata edits; original executable bytes are unchanged. For stock ELF/PE/Mach-O on Linux/macOS, set REA_GHIDRA_CHECKPOINT_DIR to a private absolute directory before starting REA (restart MCP after changing its startup environment).; Cancelling an active Ghidra request terminates its ephemeral database and discards session annotations. The selected target remains open; the next provider query imports the original artifact again.; Default-space addresses use lowercase 0x-prefixed hexadecimal; other address spaces use <percent-encoded-space>:0x<hex>.; Windows Ghidra P0 accepts native x86, x86-64, ARMNT (Thumb-2) and ARM64 PE applications and DLLs, DOS MZ images, and explicitly selected raw 6502 images; managed, hostile, sensitive, and mutable-path targets are unsupported.; The Windows bridge uses authenticated IPv4 loopback because Node path-based IPC does not expose Java AF_UNIX sockets; the endpoint file contains no bearer token.; Windows sessions require the matching packaged Windows x64 native addon, local NTFS/ReFS targets and runtimes, and Windows 10 or later. Native handles enforce path admission, private DACLs, and Job Object ownership automatically.; Pseudocode is Ghidra decompiler output, not original source and not text-equivalent to Hopper output.; External functions and functions without an analyzable body return null; other decompiler failures remain explicit.
// pseudocode: provider-specific; not original source


/* WARNING: Removing unreachable block (ram,0x000140002965) */
/* WARNING: Removing unreachable block (ram,0x000140002882) */
/* WARNING: Removing unreachable block (ram,0x000140002775) */
/* WARNING: Removing unreachable block (ram,0x000140002661) */
/* WARNING: Removing unreachable block (ram,0x000140002503) */
/* WARNING: Removing unreachable block (ram,0x000140002422) */
/* WARNING: Removing unreachable block (ram,0x00014000248c) */
/* WARNING: Removing unreachable block (ram,0x000140002549) */
/* WARNING: Removing unreachable block (ram,0x000140002733) */
/* WARNING: Removing unreachable block (ram,0x0001400027de) */
/* WARNING: Removing unreachable block (ram,0x0001400028bf) */
/* WARNING: Removing unreachable block (ram,0x000140002a65) */
/* SerialWindow::SerialWindow(QWidget*, serialib*) */

void __thiscall SerialWindow::SerialWindow(SerialWindow *this,QWidget *param_1,serialib *param_2)

{
  QFrame *this_00;
  QVBoxLayout *pQVar1;
  QWidget *pQVar2;
  QScrollArea *this_01;
  QPlainTextEdit *this_02;
  QHBoxLayout *pQVar3;
  QLineEdit *this_03;
  QPushButton *this_04;
  SerialWindow *local_188;
  QLineEdit *local_180;
  code *local_178;
  undefined8 local_170;
  basic_json local_168 [28];
  undefined4 local_14c;
  QString local_148 [8];
  undefined4 local_140;
  undefined4 local_13c;
  DigiRomFolder local_138 [80];
  basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
  local_e8 [40];
  undefined4 local_c0;
  undefined4 local_bc;
  undefined4 local_b8;
  undefined4 local_b4;
  QString local_b0 [8];
  QObject local_a8 [12];
  undefined4 local_9c;
  undefined4 local_98;
  undefined4 local_94;
  QHBoxLayout *local_90;
  QPushButton *local_88;
  QLineEdit *local_80;
  QHBoxLayout *local_78;
  QVBoxLayout *local_70;
  QWidget *local_68;
  QScrollArea *local_60;
  QWidget *local_50;
  QVBoxLayout *local_48;
  QFrame *local_40;
  
  QFlags<Qt::WindowType>::QFlags((QFlags<Qt::WindowType> *)&local_14c);
  QWidget::QWidget((QWidget *)this,param_1,local_14c);
  *(undefined ***)this = &PTR_metaObject_141542c30;
  *(undefined ***)(this + 0x10) = &PTR__SerialWindow_141542de0;
  *(serialib **)(this + 0x40) = param_2;
  DigiRomFolder::DigiRomFolder((DigiRomFolder *)(this + 0x48));
  QString::QString(local_148,"Main Window");
  QWidget::setWindowTitle((QWidget *)this,local_148);
  QString::~QString(local_148);
  this_00 = operator_new(0x30);
  QFlags<Qt::WindowType>::QFlags((QFlags<Qt::WindowType> *)&local_140);
  QFrame::QFrame(this_00,0,local_140);
  local_40 = this_00;
  QWidget::setFixedWidth((QWidget *)this_00,0xb4);
  QFrame::setFrameShape(local_40,6);
  pQVar1 = operator_new(0x20);
  QVBoxLayout::QVBoxLayout(pQVar1,(QWidget *)local_40);
  local_48 = pQVar1;
  QLayout::setContentsMargins((QLayout *)pQVar1,0,0,0,0);
  pQVar2 = operator_new(0x30);
  QFlags<Qt::WindowType>::QFlags((QFlags<Qt::WindowType> *)&local_13c);
  QWidget::QWidget(pQVar2,0,local_13c);
  local_50 = pQVar2;
  pQVar1 = operator_new(0x20);
  QVBoxLayout::QVBoxLayout(pQVar1,local_50);
  *(QVBoxLayout **)(this + 0x38) = pQVar1;
  QLayout::setContentsMargins(*(QLayout **)(this + 0x38),4,4,4,4);
  QBoxLayout::setSpacing(*(QBoxLayout **)(this + 0x38),4);
  downloadDigiRoms_abi_cxx11_();
  nlohmann::json_abi_v3_12_0::
  basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
  ::basic_json(local_e8,local_168);
  generateParsedTree(local_138,local_e8);
  DigiRomFolder::operator=((DigiRomFolder *)(this + 0x48),local_138);
  DigiRomFolder::~DigiRomFolder(local_138);
  nlohmann::json_abi_v3_12_0::
  basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
  ::~basic_json(local_e8);
  showFolder(this,(DigiRomFolder *)(this + 0x48));
  nlohmann::json_abi_v3_12_0::
  basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
  ::~basic_json((basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
                 *)local_168);
  QBoxLayout::addStretch(*(QBoxLayout **)(this + 0x38),0);
  this_01 = operator_new(0x30);
  QScrollArea::QScrollArea(this_01,(QWidget *)0x0);
  local_60 = this_01;
  QScrollArea::setWidgetResizable(this_01,true);
  QScrollArea::setWidget(local_60,local_50);
  QAbstractScrollArea::setHorizontalScrollBarPolicy((QAbstractScrollArea *)local_60,1);
  QFrame::setFrameShape((QFrame *)local_60,0);
  pQVar1 = local_48;
  QFlags<Qt::AlignmentFlag>::QFlags((QFlags<Qt::AlignmentFlag> *)&local_c0);
  QBoxLayout::addWidget((QBoxLayout *)pQVar1,local_60,0,local_c0);
  pQVar2 = operator_new(0x30);
  QFlags<Qt::WindowType>::QFlags((QFlags<Qt::WindowType> *)&local_bc);
  QWidget::QWidget(pQVar2,0,local_bc);
  local_68 = pQVar2;
  pQVar1 = operator_new(0x20);
  QVBoxLayout::QVBoxLayout(pQVar1,local_68);
  local_70 = pQVar1;
  QLayout::setContentsMargins((QLayout *)pQVar1,0,0,0,0);
  this_02 = operator_new(0x30);
  QPlainTextEdit::QPlainTextEdit(this_02,(QWidget *)0x0);
  *(QPlainTextEdit **)(this + 0x30) = this_02;
  QPlainTextEdit::setReadOnly(*(QPlainTextEdit **)(this + 0x30),true);
  QPlainTextEdit::setMaximumBlockCount(*(QPlainTextEdit **)(this + 0x30),500);
  pQVar1 = local_70;
  QFlags<Qt::AlignmentFlag>::QFlags((QFlags<Qt::AlignmentFlag> *)&local_b8);
  QBoxLayout::addWidget((QBoxLayout *)pQVar1,*(undefined8 *)(this + 0x30),0,local_b8);
  pQVar3 = operator_new(0x20);
  QHBoxLayout::QHBoxLayout(pQVar3);
  local_78 = pQVar3;
  this_03 = operator_new(0x30);
  QLineEdit::QLineEdit(this_03,(QWidget *)0x0);
  pQVar3 = local_78;
  local_80 = this_03;
  QFlags<Qt::AlignmentFlag>::QFlags((QFlags<Qt::AlignmentFlag> *)&local_b4);
  QBoxLayout::addWidget((QBoxLayout *)pQVar3,local_80,0,local_b4);
  this_04 = operator_new(0x30);
  QString::QString(local_b0,"Enviar");
  QPushButton::QPushButton(this_04,local_b0,(QWidget *)0x0);
  local_88 = this_04;
  QString::~QString(local_b0);
  local_178 = QAbstractButton::clicked;
  local_170 = 0;
  local_180 = local_80;
  local_188 = this;
  QObject::
  connect<void(QAbstractButton::*)(bool),SerialWindow::SerialWindow(QWidget*,serialib*)::_lambda()_1_>
            (local_a8,local_88,&local_178,this,&local_188,0);
  QMetaObject::Connection::~Connection((Connection *)local_a8);
  pQVar3 = local_78;
  QFlags<Qt::AlignmentFlag>::QFlags((QFlags<Qt::AlignmentFlag> *)&local_9c);
  QBoxLayout::addWidget((QBoxLayout *)pQVar3,local_88,0,local_9c);
  QBoxLayout::addLayout((QBoxLayout *)local_70,(QLayout *)local_78,0);
  pQVar3 = operator_new(0x20);
  QHBoxLayout::QHBoxLayout(pQVar3,(QWidget *)this);
  local_90 = pQVar3;
  QFlags<Qt::AlignmentFlag>::QFlags((QFlags<Qt::AlignmentFlag> *)&local_98);
  QBoxLayout::addWidget((QBoxLayout *)pQVar3,local_40,0,local_98);
  pQVar3 = local_90;
  QFlags<Qt::AlignmentFlag>::QFlags((QFlags<Qt::AlignmentFlag> *)&local_94);
  QBoxLayout::addWidget((QBoxLayout *)pQVar3,local_68,0,local_94);
  QWidget::resize((QWidget *)this,900,600);
  return;
}

